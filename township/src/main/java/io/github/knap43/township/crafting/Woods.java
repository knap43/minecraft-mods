package io.github.knap43.township.crafting;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Wood types are interchangeable: a building is made of one wood, chosen from what the stockpile
 * holds most of, and every wooden block of its design is swapped for the same block in that wood.
 */
public final class Woods {
    /** Longest names first, so "dark_oak_log" is not taken for oak. */
    public static final List<String> ALL = List.of(
            "dark_oak", "mangrove", "crimson", "warped", "spruce", "jungle", "acacia", "cherry", "bamboo", "birch", "oak");

    private Woods() {
    }

    /** The wood a vanilla block or item is made of, or null. */
    @Nullable
    public static String woodOf(ResourceLocation id) {
        if (!id.getNamespace().equals("minecraft")) return null;
        String path = id.getPath();
        if (path.startsWith("stripped_")) path = path.substring("stripped_".length());
        for (String w : ALL) if (path.startsWith(w + "_")) return w;
        return null;
    }

    @Nullable
    public static String woodOf(Block block) {
        return woodOf(BuiltInRegistries.BLOCK.getKey(block));
    }

    @Nullable
    public static String woodOf(Item item) {
        return woodOf(BuiltInRegistries.ITEM.getKey(item));
    }

    /** The wood with the most material among {@code holdings}, counting a log as four planks. */
    @Nullable
    public static String pick(Map<Item, Integer> holdings) {
        Map<String, Integer> score = new HashMap<>();
        for (Map.Entry<Item, Integer> e : holdings.entrySet()) {
            String w = woodOf(e.getKey());
            if (w == null) continue;
            int weight = new ItemStack(e.getKey()).is(ItemTags.LOGS) ? 4 : 1;
            score.merge(w, e.getValue() * weight, Integer::sum);
        }
        String best = null;
        int bestScore = 0;
        for (Map.Entry<String, Integer> e : score.entrySet()) {
            if (e.getValue() > bestScore) {
                best = e.getKey();
                bestScore = e.getValue();
            }
        }
        return best;
    }

    /** {@code state} made of {@code wood} instead, keeping its shape; unchanged if there is no such block. */
    public static BlockState remap(BlockState state, String wood) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String from = woodOf(id);
        if (from == null || from.equals(wood)) return state;
        String path = id.getPath();
        boolean stripped = path.startsWith("stripped_");
        String rest = (stripped ? path.substring("stripped_".length()) : path).substring(from.length());
        rest = suffix(rest, from, wood);
        ResourceLocation target = ResourceLocation.withDefaultNamespace((stripped ? "stripped_" : "") + wood + rest);
        Block block = BuiltInRegistries.BLOCK.getOptional(target).orElse(null);
        if (block == null) return state;
        BlockState out = block.defaultBlockState();
        for (Property<?> p : state.getProperties()) {
            Property<?> q = block.getStateDefinition().getProperty(p.getName());
            if (q != null) out = with(out, q, valueName(state, p));
        }
        return out;
    }

    /** Nether woods have stems and hyphae, bamboo has blocks, where trees have logs and wood. */
    private static String suffix(String rest, String from, String to) {
        boolean netherFrom = from.equals("crimson") || from.equals("warped");
        boolean netherTo = to.equals("crimson") || to.equals("warped");
        if (netherFrom) rest = rest.replace("_stem", "_log").replace("_hyphae", "_wood");
        if (from.equals("bamboo")) rest = rest.replace("_block", "_log");
        if (netherTo) rest = rest.replace("_log", "_stem").replace("_wood", "_hyphae");
        if (to.equals("bamboo")) rest = rest.replace("_log", "_block");
        return rest;
    }

    private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> p) {
        return p.getName(state.getValue(p));
    }

    private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> p, String value) {
        return p.getValue(value).map(v -> state.setValue(p, v)).orElse(state);
    }
}
