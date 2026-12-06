package io.github.knap43.township.worker;

import io.github.knap43.township.blueprint.Blueprint;
import io.github.knap43.township.crafting.Crafting;
import io.github.knap43.township.crafting.Woods;
import io.github.knap43.township.railway.RailwayOrder;
import io.github.knap43.township.railway.Railways;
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
    /** Set once an order is finished: what was dug up still in the satchel goes to storage first. */
    private boolean unload;
    /** The railway just finished, if any, to walk home along while unloading. */
    private RailwayOrder homeAlong;

    @Override
    public void tick(WorkContext c) {
        if (waitTimer > 0) {
            waitTimer--;
            c.idleAt(c.town.getBlockPos());
            return;
        }
        if (unload) {
            c.hold(Job.BUILDER.tool());
            if (homeAlong != null && travel(c, homeAlong, c.town.getBlockPos())) {
                c.status("Carrying what was dug up home");
                return;
            }
            if (c.deposit(s -> false) == WorkContext.Trip.BUSY) return;
            unload = false;
            homeAlong = null;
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
        RailwayOrder rail = order instanceof RailwayOrder r ? r : null;
        if (target != null) {
            work(c);
            return;
        }
        if (rail != null && railway(c, rail)) return;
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
            if (store(c, rail)) return;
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
        // Materials are fetched at home: from out along the line, walk back down it first.
        if (rail != null && travel(c, rail, c.town.getBlockPos())) {
            c.status("Heading home for materials for " + order.name());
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

    /**
     * Takes what was dug up to storage once the satchel is full, walking home along the railway
     * first if out on one. What the work still needs is kept, unless it alone fills the satchel.
     *
     * @return true while busy with it
     */
    private boolean store(WorkContext c, RailwayOrder rail) {
        if (c.freeSlots() > 0) return false;
        if (rail != null && travel(c, rail, c.town.getBlockPos())) {
            c.status("Carrying what was dug up home");
            return true;
        }
        if (c.deposit(this::needed) == WorkContext.Trip.BUSY) return true;
        return c.freeSlots() == 0 && c.deposit(s -> false) == WorkContext.Trip.BUSY;
    }

    private boolean needed(ItemStack s) {
        if (order == null) return false;
        if (crafting != null && crafting.uses.containsKey(s.getItem())) return true;
        return order.uses(s.getItem());
    }

    /**
     * The railway's own steps: making for the railhead while it lies out of reach, and laying the
     * track once a stretch's ground is ready and the track is in hand.
     *
     * @return true while busy with them
     */
    private boolean railway(WorkContext c, RailwayOrder rail) {
        if (rail.isComplete(c.level)) {
            finish(c);
            return true;
        }
        if (!rail.prepare(c.level)) {
            c.status("Walking to the railhead of the " + order.name().toLowerCase(java.util.Locale.ROOT));
            if (!travel(c, rail, rail.workSite())) c.walkTo(rail.workSite(), 4.0);
            return true;
        }
        // A station sign at each end of the line, named for the town there.
        Boolean far = rail.stationDue();
        if (far != null) {
            Item station = Railways.stationItem();
            if (c.has(station)) {
                BlockPos near = BlockPos.containing(rail.stationPoint(far));
                String name = far ? rail.destinationName : c.town.townName().getString();
                c.status("Putting up the station sign for " + name);
                c.hold(new ItemStack(station));
                if (travel(c, rail, near) || !c.walkTo(near, 5.0)) return true;
                if (rail.placeStation(c.level, far, name)) {
                    c.take(st -> st.is(station), 1);
                    c.swing();
                    c.level.playSound(null, near, SoundEvents.LANTERN_PLACE, SoundSource.BLOCKS, 0.8F, 1.0F);
                }
                c.town.setChanged();
                return true;
            }
        }
        if (!rail.groundReady(c.level)) return false;
        Item track = Railways.trackItem();
        int need = rail.pieceTrack();
        if (c.count(st -> st.is(track)) < need) return false;
        BlockPos at = rail.workSite();
        c.status("Laying track for the " + order.name().toLowerCase(java.util.Locale.ROOT));
        c.hold(new ItemStack(track));
        if (travel(c, rail, at) || !c.walkTo(at, 5.0)) return true;
        c.lookAt(at);
        if (++timer % 5 == 0) c.swing();
        if (timer < 40) return true;
        timer = 0;
        c.take(st -> st.is(track), need);
        rail.layPiece(c.level);
        c.town.setChanged();
        c.level.playSound(null, at, SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.4F, 1.6F);
        return true;
    }

    /**
     * Walks a stretch along the railway towards {@code dest}, if it is far off.
     *
     * @return true while still on the way
     */
    private static boolean travel(WorkContext c, RailwayOrder rail, BlockPos dest) {
        BlockPos here = c.villager.blockPosition();
        if (here.distSqr(dest) < 40 * 40) return false;
        BlockPos step = rail.stepToward(here, dest);
        if (step == null) return false;
        c.walkTo(step, 3.0);
        return true;
    }

    private void work(WorkContext c) {
        BlockState world = c.level.getBlockState(target);
        Blueprint.Placement planned = placing != null ? placing : targetPlacement();
        boolean stillNeeded = placing == null
                ? order.mustClear(c.level, world, planned) && !order.leaveAlone(c.level, target, world)
                : order.mustPlace(c.level, world, placing) && !order.mustClear(c.level, world, placing);
        if (!stillNeeded) {
            done();
            return;
        }
        if (placing == null) {
            c.hold(Job.BUILDER.tool());
            c.status("Clearing the site for " + order.name());
        } else {
            Item cost = order.material(c.level, placing, c::has);
            if (cost != Items.AIR && !c.has(cost)) {
                done();
                return;
            }
            c.hold(cost == Items.AIR ? Job.BUILDER.tool() : new ItemStack(cost));
            c.status("Building " + order.name());
        }
        order.claim(target, c.villager.getUUID(), c.now());
        if (order instanceof RailwayOrder rail && travel(c, rail, target)) return;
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
            Item cost = order.material(c.level, placing, c::has);
            if (cost != Items.AIR) {
                c.take(s -> s.is(cost), 1);
                if (cost == Items.WATER_BUCKET || cost == Items.LAVA_BUCKET) c.give(new ItemStack(Items.BUCKET));
            }
            Blueprint.Placement made = new Blueprint.Placement(placing.pos(), order.stateFor(placing, cost), placing.late(), placing.companion());
            ConstructionOrder.place(c.level, made);
            var sound = made.state().getSoundType(c.level, target, c.villager);
            c.level.playSound(null, target, sound.getPlaceSound(), net.minecraft.sounds.SoundSource.BLOCKS,
                    (sound.getVolume() + 1) / 2F, sound.getPitch() * 0.8F);
            c.swing();
            done();
        }
    }

    private Blueprint.Placement targetPlacement() {
        for (Blueprint.Placement p : order.placements()) if (p.pos().equals(target)) return p;
        return new Blueprint.Placement(target, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), false, false);
    }

    private void done() {
        if (order != null && target != null) order.release(target);
        target = null;
        placing = null;
        timer = 0;
    }

    private void finish(WorkContext c) {
        Component message = order.finishedMessage(io.github.knap43.township.appearance.Names.of(c.villager.getUUID()));
        c.town.removeOrder(order.id);
        homeAlong = order instanceof RailwayOrder r ? r : null;
        unload = true;
        order = null;
        if (c.town.owner() != null) {
            ServerPlayer owner = c.level.getServer().getPlayerList().getPlayer(c.town.owner());
            if (owner != null) owner.sendSystemMessage(message);
        }
    }

    @Override
    public void stop(WorkContext c) {
        if (target != null) c.cracks(target, -1);
        done();
    }
}
