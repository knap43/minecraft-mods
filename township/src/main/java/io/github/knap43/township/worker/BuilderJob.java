package io.github.knap43.township.worker;

import io.github.knap43.township.blueprint.Blueprint;
import io.github.knap43.township.town.ConstructionOrder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.StringJoiner;

/**
 * Works through the town's construction orders in turn: first knocks out whatever stands in the
 * way, top-down, then lays the blueprint bottom-up with materials fetched from the stockpile.
 */
final class BuilderJob implements JobBehavior {
    private static final ItemStack BREAKER = new ItemStack(Items.IRON_PICKAXE);

    private ConstructionOrder order;
    private BlockPos target;
    private Blueprint.Placement placing;
    private int timer;
    private int waitTimer;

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
            wanted.put(e.getKey(), Math.min(e.getValue(), e.getKey().getDefaultMaxStackSize()));
            stacks++;
        }
        WorkContext.Trip trip = c.fetch(wanted);
        if (trip == WorkContext.Trip.EMPTY) {
            c.status("Needs " + missing(c, remaining) + " for " + order.name());
            waitTimer = 100;
        }
    }

    private boolean needed(ItemStack s) {
        if (order == null) return false;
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
        if (!c.walkTo(target, 4.5)) return;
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

    private static String missing(WorkContext c, Map<Item, Integer> remaining) {
        Map<Item, Integer> stock = c.town.stock(c.level);
        StringJoiner j = new StringJoiner(", ");
        int shown = 0;
        for (Map.Entry<Item, Integer> e : remaining.entrySet()) {
            int lack = e.getValue() - stock.getOrDefault(e.getKey(), 0) - c.count(s -> s.is(e.getKey()));
            if (lack <= 0) continue;
            if (shown++ == 3) {
                j.add("…");
                break;
            }
            j.add(lack + " " + new ItemStack(e.getKey()).getHoverName().getString());
        }
        return j.length() == 0 ? "materials" : j.toString();
    }

    @Override
    public void stop(WorkContext c) {
        if (target != null) c.cracks(target, -1);
        done();
    }
}
