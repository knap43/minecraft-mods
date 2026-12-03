package io.github.knap43.township.crafting;

import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.Tags;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.WeakHashMap;

/**
 * What builders know of the recipe book: crafting, stonecutting and smelting, all done on the spot
 * without a furnace or fuel. It breaks items down to raw materials, and plans how to make an item
 * from what is at hand.
 *
 * <p>Raw materials are what the land gives: anything no recipe makes, plus logs, wool, natural stone,
 * soil and sand, which have recipes but are gathered, not made. Recipes that lead back to the item
 * being made (an ingot from its block, a block from its ingots) are never followed.
 */
public final class Crafting {
    /** A recipe reduced to its inputs, one per filled slot, and its result. */
    public record Rule(List<Ingredient> inputs, Item output, int count) {
    }

    /** Use {@code rule} {@code times} over, with {@code chosen} filling its input slots in order. */
    public record Step(Rule rule, int times, List<Item> chosen) {
    }

    /** How to make something: what to take from the satchel and stockpile, and the steps in order. */
    public static final class Plan {
        public final Map<Item, Integer> uses = new LinkedHashMap<>();
        public final List<Step> steps = new ArrayList<>();
        final Map<Item, Integer> produced = new HashMap<>();

        Plan copy() {
            Plan p = new Plan();
            p.uses.putAll(uses);
            p.steps.addAll(steps);
            p.produced.putAll(produced);
            return p;
        }

        void set(Plan other) {
            uses.clear();
            uses.putAll(other.uses);
            steps.clear();
            steps.addAll(other.steps);
            produced.clear();
            produced.putAll(other.produced);
        }
    }

    private static final double NONE = 1e9;
    private static final int MAX_DEPTH = 6;
    private static final int CANDIDATES = 4;
    private static final Map<RecipeManager, Crafting> CACHE = new WeakHashMap<>();

    private final Map<Item, List<Rule>> byOutput = new HashMap<>();
    private final Map<Item, Double> costs = new HashMap<>();

    public static Crafting of(RecipeManager recipes, HolderLookup.Provider registries) {
        synchronized (CACHE) {
            return CACHE.computeIfAbsent(recipes, r -> new Crafting(r, registries));
        }
    }

    /** Forgets what was learned from {@code recipes}, after they changed. */
    public static void forget(RecipeManager recipes) {
        synchronized (CACHE) {
            CACHE.remove(recipes);
        }
    }

    private Crafting(RecipeManager recipes, HolderLookup.Provider registries) {
        for (RecipeHolder<?> holder : recipes.getRecipes()) {
            Recipe<?> r = holder.value();
            RecipeType<?> type = r.getType();
            if (type != RecipeType.CRAFTING && type != RecipeType.STONECUTTING && type != RecipeType.SMELTING) continue;
            if (r.isSpecial()) continue;
            ItemStack out;
            try {
                out = r.getResultItem(registries);
            } catch (RuntimeException e) {
                continue;
            }
            if (out.isEmpty()) continue;
            List<Ingredient> inputs = new ArrayList<>();
            boolean usable = true;
            for (Ingredient ing : r.getIngredients()) {
                if (ing.isEmpty()) continue;
                ItemStack[] items = ing.getItems();
                if (items.length == 0) {
                    usable = false;
                    break;
                }
                for (ItemStack s : items) {
                    // Left to players: recipes that hand something back, like a bucket; recycling
                    // tools, armour or beds; and smelting ore blocks, which miners never bring home.
                    if (s.hasCraftingRemainingItem() || s.getMaxStackSize() == 1 || s.is(Tags.Items.ORES)) usable = false;
                }
                inputs.add(ing);
            }
            if (!usable || inputs.isEmpty()) continue;
            byOutput.computeIfAbsent(out.getItem(), k -> new ArrayList<>()).add(new Rule(List.copyOf(inputs), out.getItem(), out.getCount()));
        }
        findClosedLoops();
    }

    // ---- closed loops ----------------------------------------------------------------------

    private final Set<Item> closed = new HashSet<>();
    private final Map<Item, Integer> index = new HashMap<>(), low = new HashMap<>();
    private final ArrayDeque<Item> stack = new ArrayDeque<>();
    private final Set<Item> onStack = new HashSet<>();
    private int counter;

    /**
     * Groups of items that only make one another, like coal and the coal block or raw iron and its
     * block, with no recipe bringing anything in from outside: such items are gathered, so they
     * count as raw. Iron ingots, which also come from smelting raw iron, stay craftable.
     */
    private void findClosedLoops() {
        for (Item item : new ArrayList<>(byOutput.keySet())) if (!index.containsKey(item)) strongConnect(item);
        index.clear();
        low.clear();
    }

    private void strongConnect(Item v) {
        index.put(v, counter);
        low.put(v, counter);
        counter++;
        stack.push(v);
        onStack.add(v);
        for (Rule r : byOutput.get(v)) {
            for (Ingredient ing : r.inputs) {
                for (ItemStack s : ing.getItems()) {
                    Item w = s.getItem();
                    if (!byOutput.containsKey(w)) continue;
                    if (!index.containsKey(w)) {
                        strongConnect(w);
                        low.put(v, Math.min(low.get(v), low.get(w)));
                    } else if (onStack.contains(w)) {
                        low.put(v, Math.min(low.get(v), index.get(w)));
                    }
                }
            }
        }
        if (!low.get(v).equals(index.get(v))) return;
        Set<Item> group = new HashSet<>();
        Item w;
        do {
            w = stack.pop();
            onStack.remove(w);
            group.add(w);
        } while (w != v);
        for (Item m : group) {
            for (Rule r : byOutput.get(m)) {
                boolean opensOut = true;
                for (Ingredient ing : r.inputs) {
                    boolean outside = false;
                    for (ItemStack s : ing.getItems()) if (!group.contains(s.getItem())) outside = true;
                    if (!outside) opensOut = false;
                }
                if (opensOut) return;
            }
        }
        // Mods add loops of their own: Terralith turns stone slabs back into cobblestone, closing
        // cobblestone → stone → slab → cobblestone. A loop holding a natural material is made from
        // it; otherwise its loose members (coal, raw iron) are the raw ones, not their blocks.
        for (Item m : group) if (isNatural(m)) return;
        List<Item> loose = new ArrayList<>();
        for (Item m : group) if (!(m instanceof BlockItem)) loose.add(m);
        closed.addAll(loose.isEmpty() ? group : loose);
    }

    // ---- raw materials -------------------------------------------------------------------------

    public boolean isRaw(Item item) {
        return isNatural(item) || !byOutput.containsKey(item) || closed.contains(item);
    }

    /** Gathered from the land whatever recipes say: logs, wool, cobbles, natural stone, soil and sand. */
    private static boolean isNatural(Item item) {
        ItemStack s = new ItemStack(item);
        if (s.is(ItemTags.LOGS) || s.is(ItemTags.WOOL) || s.is(ItemTags.LEAVES) || s.is(ItemTags.SAPLINGS)
                || s.is(ItemTags.STONE_CRAFTING_MATERIALS) || s.is(Tags.Items.COBBLESTONES)) return true;
        if (item instanceof BlockItem bi) {
            BlockState b = bi.getBlock().defaultBlockState();
            // Stone and deepslate are mined as cobbles and smelted back, so they are not raw.
            if (b.is(Blocks.STONE) || b.is(Blocks.DEEPSLATE)) return false;
            return b.is(BlockTags.BASE_STONE_OVERWORLD) || b.is(BlockTags.BASE_STONE_NETHER) || b.is(BlockTags.DIRT)
                    || b.is(BlockTags.SAND) || b.is(Blocks.GRAVEL) || b.is(Blocks.CLAY);
        }
        return false;
    }

    /** Raw materials per item made, through the cheapest recipes; {@link #NONE} if it cannot be made. */
    private double cost(Item item, Set<Item> path) {
        if (isRaw(item)) return 1;
        // Checked before the remembered cost, so nothing is ever made from itself.
        if (path.contains(item)) return NONE;
        Double known = costs.get(item);
        if (known != null) return known;
        if (path.size() >= MAX_DEPTH) return NONE;
        path.add(item);
        double best = NONE;
        for (Rule r : byOutput.get(item)) best = Math.min(best, ruleCost(r, path));
        path.remove(item);
        // Only results worked out from the top are kept: deeper ones may have been cut short by the path.
        if (path.isEmpty()) costs.put(item, best);
        return best;
    }

    private double ruleCost(Rule r, Set<Item> path) {
        double sum = 0;
        for (Ingredient ing : r.inputs) {
            double b = NONE;
            for (ItemStack s : ing.getItems()) b = Math.min(b, cost(s.getItem(), path));
            sum += b;
            if (sum >= NONE) return NONE;
        }
        return sum / r.count;
    }

    /** The cheapest item for an input slot, preferring loose items to blocks when they cost the same. */
    private Item cheapest(Ingredient ing, Set<Item> path) {
        Item best = null;
        double bestCost = NONE + 1;
        for (ItemStack s : ing.getItems()) {
            double c = cost(s.getItem(), path) + (s.getItem() instanceof BlockItem ? 0.001 : 0);
            if (c < bestCost) {
                best = s.getItem();
                bestCost = c;
            }
        }
        return best;
    }

    @Nullable
    private Rule bestRule(Item item, Set<Item> path) {
        Rule best = null;
        double bestCost = NONE;
        for (Rule r : byOutput.getOrDefault(item, List.of())) {
            double c = ruleCost(r, path);
            if (c < bestCost) {
                best = r;
                bestCost = c;
            }
        }
        return best;
    }

    /** Adds the raw materials for {@code n} of {@code item} to {@code out}. */
    private void expand(Item item, int n, Map<Item, Integer> out, Set<Item> path) {
        if (n <= 0) return;
        Rule rule = isRaw(item) || path.contains(item) || path.size() >= MAX_DEPTH ? null : bestRule(item, path);
        if (rule == null) {
            out.merge(item, n, Integer::sum);
            return;
        }
        int times = (n + rule.count - 1) / rule.count;
        path.add(item);
        // Slots filled with the same thing are added up before rounding: eight nugget slots of six
        // lanterns make 48 nuggets, six ingots, not eight.
        Map<Item, Integer> inputs = new LinkedHashMap<>();
        for (Ingredient ing : rule.inputs) {
            Item in = cheapest(ing, path);
            if (in != null) inputs.merge(in, times, Integer::sum);
        }
        for (Map.Entry<Item, Integer> in : inputs.entrySet()) expand(in.getKey(), in.getValue(), out, path);
        path.remove(item);
    }

    /** Raw materials for everything in {@code items}, most needed first; logs are pooled if asked. */
    public Map<Item, Integer> raw(Map<Item, Integer> items, boolean poolLogs) {
        Map<Item, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<Item, Integer> e : items.entrySet()) expand(e.getKey(), e.getValue(), out, new HashSet<>());
        return sorted(poolLogs ? pool(out) : out);
    }

    /**
     * Raw materials still missing for {@code needed}, given {@code available}: ready-made items are
     * used first, the rest is broken down and met from the raw materials at hand.
     */
    public Map<Item, Integer> shortfall(Map<Item, Integer> needed, Map<Item, Integer> available, boolean poolLogs) {
        Map<Item, Integer> direct = new HashMap<>(available);
        Map<Item, Integer> rawLeft = new HashMap<>(poolLogs ? pool(available) : available);
        Map<Item, Integer> lack = new LinkedHashMap<>();
        for (Map.Entry<Item, Integer> e : needed.entrySet()) {
            int have = direct.getOrDefault(e.getKey(), 0);
            int used = Math.min(have, e.getValue());
            direct.put(e.getKey(), have - used);
            int n = e.getValue() - used;
            if (n <= 0) continue;
            Map<Item, Integer> raw = new LinkedHashMap<>();
            expand(e.getKey(), n, raw, new HashSet<>());
            for (Map.Entry<Item, Integer> r : (poolLogs ? pool(raw) : raw).entrySet()) {
                int h = rawLeft.getOrDefault(r.getKey(), 0);
                int u = Math.min(h, r.getValue());
                rawLeft.put(r.getKey(), h - u);
                if (r.getValue() > u) lack.merge(r.getKey(), r.getValue() - u, Integer::sum);
            }
        }
        return sorted(lack);
    }

    /** All logs counted as one: shown as "logs (any wood)". */
    public static Map<Item, Integer> pool(Map<Item, Integer> items) {
        Map<Item, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<Item, Integer> e : items.entrySet()) {
            Item key = new ItemStack(e.getKey()).is(ItemTags.LOGS) ? Items.OAK_LOG : e.getKey();
            out.merge(key, e.getValue(), Integer::sum);
        }
        return out;
    }

    private static Map<Item, Integer> sorted(Map<Item, Integer> m) {
        List<Map.Entry<Item, Integer>> list = new ArrayList<>(m.entrySet());
        list.removeIf(e -> e.getValue() <= 0);
        list.sort(Map.Entry.<Item, Integer>comparingByValue().reversed());
        Map<Item, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<Item, Integer> e : list) out.put(e.getKey(), e.getValue());
        return out;
    }

    /** The name to show for an item of a pooled list. */
    public static Component label(Item item, boolean pooled) {
        return pooled && item == Items.OAK_LOG ? Component.literal("Logs (any wood)") : new ItemStack(item).getHoverName();
    }

    /** "12 Cobblestone, 4 Logs (any wood), …" for status lines. */
    public static String describe(Map<Item, Integer> items, boolean pooled, int max) {
        StringJoiner j = new StringJoiner(", ");
        int shown = 0;
        for (Map.Entry<Item, Integer> e : items.entrySet()) {
            if (shown++ == max) {
                j.add("…");
                break;
            }
            j.add(e.getValue() + " " + label(e.getKey(), pooled).getString());
        }
        return j.toString();
    }

    // ---- planning --------------------------------------------------------------------------

    /** How to make {@code count} of {@code target} from {@code available}, or null if it cannot be done. */
    @Nullable
    public Plan plan(Item target, int count, Map<Item, Integer> available) {
        Plan plan = new Plan();
        Map<Item, Integer> avail = new HashMap<>(available);
        return need(target, count, avail, plan, new HashSet<>()) ? plan : null;
    }

    private boolean need(Item item, int n, Map<Item, Integer> avail, Plan plan, Set<Item> path) {
        // Leftovers of earlier steps first, then what is at hand.
        int spare = plan.produced.getOrDefault(item, 0);
        int fromSpare = Math.min(spare, n);
        if (fromSpare > 0) plan.produced.put(item, spare - fromSpare);
        n -= fromSpare;
        int have = avail.getOrDefault(item, 0);
        int use = Math.min(have, n);
        if (use > 0) {
            avail.put(item, have - use);
            plan.uses.merge(item, use, Integer::sum);
            n -= use;
        }
        if (n == 0) return true;
        if (isRaw(item) || path.contains(item) || path.size() >= MAX_DEPTH) return false;

        path.add(item);
        try {
            List<Rule> rules = new ArrayList<>(byOutput.get(item));
            Map<Rule, Double> ruleCosts = new HashMap<>();
            // Ordering only: cycles are caught as the plan is worked out.
            for (Rule r : rules) ruleCosts.put(r, ruleCost(r, new HashSet<>()));
            rules.removeIf(r -> ruleCosts.get(r) >= NONE);
            rules.sort(Comparator.comparingDouble(ruleCosts::get));
            for (Rule r : rules) {
                int times = (n + r.count - 1) / r.count;
                Map<Item, Integer> availBefore = new HashMap<>(avail);
                Plan planBefore = plan.copy();
                List<Item> chosen = new ArrayList<>();
                boolean ok = true;
                for (Ingredient ing : r.inputs) {
                    Item pick = null;
                    for (Item cand : candidates(ing, avail)) {
                        Map<Item, Integer> a = new HashMap<>(avail);
                        Plan p = plan.copy();
                        if (need(cand, times, a, p, path)) {
                            avail.clear();
                            avail.putAll(a);
                            plan.set(p);
                            pick = cand;
                            break;
                        }
                    }
                    if (pick == null) {
                        ok = false;
                        break;
                    }
                    chosen.add(pick);
                }
                if (ok) {
                    plan.steps.add(new Step(r, times, chosen));
                    int surplus = times * r.count - n;
                    if (surplus > 0) plan.produced.merge(item, surplus, Integer::sum);
                    return true;
                }
                avail.clear();
                avail.putAll(availBefore);
                plan.set(planBefore);
            }
            return false;
        } finally {
            path.remove(item);
        }
    }

    /** Items worth trying for an input slot: those at hand first, then the cheapest to make. */
    private List<Item> candidates(Ingredient ing, Map<Item, Integer> avail) {
        List<Item> items = new ArrayList<>();
        for (ItemStack s : ing.getItems()) if (!items.contains(s.getItem())) items.add(s.getItem());
        items.sort(Comparator.<Item>comparingInt(i -> -avail.getOrDefault(i, 0)).thenComparingDouble(i -> cost(i, new HashSet<>())));
        return items.size() > CANDIDATES ? items.subList(0, CANDIDATES) : items;
    }
}
