package io.github.knap43.township.worker;

import io.github.knap43.township.blueprint.Blueprint;
import io.github.knap43.township.crafting.Crafting;
import io.github.knap43.township.crafting.Woods;
import io.github.knap43.township.town.ConstructionOrder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Works through the town's construction orders in turn: first knocks out whatever stands in the
 * way, top-down, then lays the blueprint bottom-up with materials fetched from the stockpile.
 * Whatever the stockpile does not hold ready-made, the builder makes from raw materials, crafting
 * and smelting on the spot. Each building is made of one wood: the one the stockpile has most of.
 */
final class BuilderJob implements JobBehavior {
    private static final ItemStack BREAKER = new ItemStack(Items.IRON_PICKAXE);

    private ConstructionOrder order;
    private BlockPos target;
    private Blueprint.Placement placing;
    private int timer;
    private int waitTimer;
    /** What is being made from raw materials, and how long the builder has worked at it. */
    private Crafting.Plan crafting;
    private Item craftingItem;
    private int craftTimer;

    @Override
    public void tick(WorkContext c) {
        if (waitTimer > 0) {
            waitTimer--;
            c.idleAt(c.town.getBlockPos());
            return;
        }
        if (order == null || c.town.order(order.id) == null) {
            order = c.town.orders().isEmpty() ? null : c.town.orders().get(0);
            target = null;
            placing = null;
        }
        if (order == null) {
            c.hold(Job.BUILDER.tool());
            WorkContext.Trip trip = c.deposit(s -> false);
            if (trip == WorkContext.Trip.DONE) {
                c.status("No construction orders");
                c.idleAt(c.town.getBlockPos());
            }
            return;
        }
        if (order.placements() == null) {
            c.town.removeOrder(order.id);
            order = null;
            return;
        }
        if (target != null) {
            work(c);
            return;
        }
        if (order.needsWood()) {
            String wood = Woods.pick(holdings(c, c.town.stock(c.level)));
            if (wood != null) {
                order.chooseWood(wood);
                c.town.setChanged();
            }
        }

        long now = c.now();
        BlockPos clear = order.nextClear(c.level, c.villager.getUUID(), now);
        if (clear != null) {
            if (c.freeSlots() == 0 && c.deposit(this::needed) == WorkContext.Trip.BUSY) return;
            target = clear;
            placing = null;
            timer = 0;
            order.claim(target, c.villager.getUUID(), now);
            return;
        }

        Blueprint.Placement next = order.nextPlace(c.level, c.villager.getUUID(), now, c::has);
        if (next != null) {
            target = next.pos();
            placing = next;
            timer = 0;
            order.claim(target, c.villager.getUUID(), now);
            return;
        }

        if (order.isComplete(c.level)) {
            finish(c);
            return;
        }
        Map<Item, Integer> remaining = order.remainingCost(c.level);
        if (c.freeSlots() <= 2 && c.deposit(this::needed) == WorkContext.Trip.BUSY) return;
        Map<Item, Integer> stock = c.town.stock(c.level);
        Map<Item, Integer> wanted = new LinkedHashMap<>();
        int stacks = 0;
        for (Map.Entry<Item, Integer> e : remaining.entrySet()) {
            if (stacks >= c.freeSlots() + 2) break;
            if (stock.getOrDefault(e.getKey(), 0) <= 0) continue;
            int amount = Math.min(e.getValue(), e.getKey().getDefaultMaxStackSize());
            if (c.count(s -> s.is(e.getKey())) >= amount) continue;
            wanted.put(e.getKey(), amount);
            stacks++;
        }
        if (!wanted.isEmpty() && c.fetch(wanted) != WorkContext.Trip.EMPTY) return;
        if (craft(c, remaining, stock)) return;
        crafting = null;
        boolean pooled = order.wood() == null;
        Crafting recipes = Crafting.of(c.level.getRecipeManager(), c.level.registryAccess());
        Map<Item, Integer> lack = recipes.shortfall(remaining, holdings(c, stock), pooled);
        c.status("Needs " + (lack.isEmpty() ? "materials" : Crafting.describe(lack, pooled, 3)) + " for " + order.name());
        waitTimer = 100;
    }

    /** The stockpile and the satchel together. */
    private static Map<Item, Integer> holdings(WorkContext c, Map<Item, Integer> stock) {
        Map<Item, Integer> all = new HashMap<>(stock);
        for (int i = 0; i < c.inv().getSlots(); i++) {
            ItemStack s = c.inv().getStackInSlot(i);
            if (!s.isEmpty()) all.merge(s.getItem(), s.getCount(), Integer::sum);
        }
        return all;
    }

    /**
     * Makes the first missing material that can be made from what is at hand: fetches the raw
     * materials, then crafts and smelts them in the satchel.
     *
     * @return true while busy with it
     */
    private boolean craft(WorkContext c, Map<Item, Integer> remaining, Map<Item, Integer> stock) {
        Crafting recipes = Crafting.of(c.level.getRecipeManager(), c.level.registryAccess());
        Map<Item, Integer> at = holdings(c, stock);
        // A plan in hand is kept while it still holds, so the recipe book is not searched every tick.
        if (crafting != null && (!remaining.containsKey(craftingItem) || !covered(crafting, at))) crafting = null;
        for (Map.Entry<Item, Integer> e : remaining.entrySet()) {
            Item item = e.getKey();
            if (crafting != null && item != craftingItem) continue;
            if (c.has(item)) continue;
            if (order.wood() == null && Woods.woodOf(item) != null && order.needsWood()) continue;
            Crafting.Plan plan = crafting;
            if (plan == null) {
                int batch = Math.min(e.getValue(), item.getDefaultMaxStackSize() == 1 ? 2 : 16);
                plan = recipes.plan(item, batch, at);
                if (plan == null || plan.steps.isEmpty()) continue;
                crafting = plan;
                craftingItem = item;
                craftTimer = 0;
            }
            boolean ready = true;
            for (Map.Entry<Item, Integer> u : plan.uses.entrySet()) {
                if (c.count(st -> st.is(u.getKey())) < u.getValue()) ready = false;
            }
            if (!ready) {
                if (c.freeSlots() == 0 && c.deposit(this::needed) == WorkContext.Trip.BUSY) return true;
                c.status("Fetching materials to make " + new ItemStack(item).getHoverName().getString());
                if (c.fetch(plan.uses) != WorkContext.Trip.EMPTY) return true;
                crafting = null;
                continue;
            }
            c.status("Making " + new ItemStack(item).getHoverName().getString() + " for " + order.name());
            c.hold(Job.BUILDER.tool());
            if (++craftTimer % 6 == 0) c.swing();
            if (craftTimer < 30) return true;
            craftTimer = 0;
            make(c, plan);
            crafting = null;
            return true;
        }
        return false;
    }

    /** True while the satchel and stockpile still hold everything the plan takes. */
    private static boolean covered(Crafting.Plan plan, Map<Item, Integer> at) {
        for (Map.Entry<Item, Integer> u : plan.uses.entrySet()) {
            if (at.getOrDefault(u.getKey(), 0) < u.getValue()) return false;
        }
        return true;
    }

    /** Works through the plan's steps in the satchel; stops if something went missing meanwhile. */
    private static void make(WorkContext c, Crafting.Plan plan) {
        for (Crafting.Step step : plan.steps) {
            Map<Item, Integer> inputs = new HashMap<>();
            for (Item in : step.chosen()) inputs.merge(in, step.times(), Integer::sum);
            for (Map.Entry<Item, Integer> in : inputs.entrySet()) {
                if (c.count(st -> st.is(in.getKey())) < in.getValue()) return;
            }
            for (Map.Entry<Item, Integer> in : inputs.entrySet()) c.take(st -> st.is(in.getKey()), in.getValue());
            int made = step.times() * step.rule().count();
            Item out = step.rule().output();
            while (made > 0) {
                int n = Math.min(made, out.getDefaultMaxStackSize());
                c.give(new ItemStack(out, n));
                made -= n;
            }
        }
        c.level.playSound(null, c.villager.blockPosition(), SoundEvents.VILLAGER_WORK_TOOLSMITH, SoundSource.NEUTRAL, 0.6F, 1.0F);
    }

    private boolean needed(ItemStack s) {
        if (order == null) return false;
        if (crafting != null && crafting.uses.containsKey(s.getItem())) return true;
        for (Blueprint.Placement p : order.placements()) {
            if (Blueprint.costOf(p.state()) == s.getItem()) return true;
        }
        return false;
    }

    private void work(WorkContext c) {
        BlockState world = c.level.getBlockState(target);
        boolean stillNeeded = placing == null
                ? ConstructionOrder.needsClear(world, targetState())
                : ConstructionOrder.needsPlace(world, placing.state()) && !ConstructionOrder.needsClear(world, placing.state());
        if (!stillNeeded) {
            done();
            return;
        }
        if (placing == null) {
            c.hold(Job.BUILDER.tool());
            c.status("Clearing the site for " + order.name());
        } else {
            Item cost = Blueprint.costOf(placing.state());
            if (cost != Items.AIR && !c.has(cost)) {
                done();
                return;
            }
            c.hold(cost == Items.AIR ? Job.BUILDER.tool() : new ItemStack(cost));
            c.status("Building " + order.name());
        }
        order.claim(target, c.villager.getUUID(), c.now());
        if (!c.walkTo(target, 4.5)) {
            if (c.noFooting(target)) {
                order.defer(target, c.now());
                target = null;
                placing = null;
                timer = 0;
            }
            return;
        }
        c.lookAt(target);
        timer++;
        if (placing == null) {
            int total = c.breakTime(target);
            if (timer % 6 == 0) c.swing();
            c.cracks(target, Math.min(9, timer * 10 / total));
            if (timer >= total) {
                c.breakBlock(target, BREAKER, true);
                done();
            }
        } else if (timer >= 6) {
            Item cost = Blueprint.costOf(placing.state());
            if (cost != Items.AIR) {
                c.take(s -> s.is(cost), 1);
                if (cost == Items.WATER_BUCKET || cost == Items.LAVA_BUCKET) c.give(new ItemStack(Items.BUCKET));
            }
            ConstructionOrder.place(c.level, placing);
            var sound = placing.state().getSoundType(c.level, target, c.villager);
            c.level.playSound(null, target, sound.getPlaceSound(), net.minecraft.sounds.SoundSource.BLOCKS,
                    (sound.getVolume() + 1) / 2F, sound.getPitch() * 0.8F);
            c.swing();
            done();
        }
    }

    private BlockState targetState() {
        for (Blueprint.Placement p : order.placements()) if (p.pos().equals(target)) return p.state();
        return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
    }

    private void done() {
        if (order != null && target != null) order.release(target);
        target = null;
        placing = null;
        timer = 0;
    }

    private void finish(WorkContext c) {
        String name = order.name();
        c.town.removeOrder(order.id);
        order = null;
        if (c.town.owner() != null) {
            ServerPlayer owner = c.level.getServer().getPlayerList().getPlayer(c.town.owner());
            if (owner != null) {
                owner.sendSystemMessage(Component.translatable("message.township.built", name,
                        io.github.knap43.township.appearance.Names.of(c.villager.getUUID())));
            }
        }
    }

    @Override
    public void stop(WorkContext c) {
        if (target != null) c.cracks(target, -1);
        done();
    }
}
