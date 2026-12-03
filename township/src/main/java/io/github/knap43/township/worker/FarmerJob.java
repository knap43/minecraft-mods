package io.github.knap43.township.worker;

import io.github.knap43.township.town.WorkSite;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Tills soil by water, sows whatever seed it has, and harvests and replants ripe crops. */
final class FarmerJob implements JobBehavior {
    private enum Task { HARVEST, SOW, TILL, CLEAR }

    private BlockPos target;
    private Task task;
    private int timer;
    private int cooldown;

    @Override
    public void tick(WorkContext c) {
        WorkSite site = c.site();
        c.hold(Job.FARMER.tool());
        if (site == null) {
            c.status("No farm field assigned");
            c.idleAt(c.town.getBlockPos());
            return;
        }
        if (target != null) {
            work(c);
            return;
        }
        if (c.nearlyFull() && c.deposit(FarmerJob::keep) != WorkContext.Trip.DONE) return;
        if (c.collectItems(WorkContext.aabb(site.volume()))) return;
        if (cooldown-- > 0) {
            c.idleAt(site.center());
            return;
        }
        boolean seeds = c.count(FarmerJob::isSeed) > 0;
        if (!seeds) {
            WorkContext.Trip trip = c.fetchAny(FarmerJob::isSeed, 32);
            if (trip == WorkContext.Trip.BUSY) return;
            seeds = trip == WorkContext.Trip.DONE;
        }
        pick(c, site, seeds);
        if (target == null) {
            WorkContext.Trip trip = c.deposit(FarmerJob::keep);
            if (trip == WorkContext.Trip.BUSY) return;
            cooldown = 60;
            if (trip == WorkContext.Trip.EMPTY) return;
            c.status(seeds ? "Waiting for the crops to ripen" : "Waiting for the crops — out of seeds");
        }
    }

    static boolean isSeed(ItemStack s) {
        return s.getItem() instanceof BlockItem bi && bi.getBlock() instanceof CropBlock;
    }

    private static boolean keep(ItemStack s) {
        return isSeed(s) && s.getCount() <= 32;
    }

    private void pick(WorkContext c, WorkSite site, boolean seeds) {
        double best = Double.MAX_VALUE;
        target = null;
        for (int x = site.min.getX(); x <= site.max.getX(); x++) {
            for (int z = site.min.getZ(); z <= site.max.getZ(); z++) {
                BlockPos ground = surface(c, x, z, site);
                if (ground == null) continue;
                Task t = taskFor(c, ground, seeds);
                if (t == null) continue;
                BlockPos at = t == Task.TILL || t == Task.SOW ? ground : ground.above();
                if (t == Task.CLEAR) at = ground.above();
                double d = at.distToCenterSqr(c.villager.position()) - (t == Task.HARVEST ? 64 : 0);
                if (d < best) {
                    best = d;
                    target = at;
                    task = t;
                }
            }
        }
        timer = 0;
    }

    /** The top solid block of the column, the one crops would stand on. */
    private static BlockPos surface(WorkContext c, int x, int z, WorkSite site) {
        for (int y = site.max.getY() + 2; y >= site.min.getY() - 2; y--) {
            BlockPos p = new BlockPos(x, y, z);
            BlockState s = c.level.getBlockState(p);
            if (s.isAir() || s.getBlock() instanceof CropBlock || s.canBeReplaced() && s.getFluidState().isEmpty()) continue;
            return p;
        }
        return null;
    }

    private static Task taskFor(WorkContext c, BlockPos ground, boolean seeds) {
        BlockState soil = c.level.getBlockState(ground);
        BlockState above = c.level.getBlockState(ground.above());
        if (above.getBlock() instanceof CropBlock crop) return crop.isMaxAge(above) ? Task.HARVEST : null;
        if (soil.is(Blocks.FARMLAND)) return above.isAir() && seeds ? Task.SOW : null;
        if ((soil.is(Blocks.GRASS_BLOCK) || soil.is(Blocks.DIRT)) && nearWater(c, ground)) {
            if (!above.isAir()) return above.canBeReplaced() && above.getFluidState().isEmpty() ? Task.CLEAR : null;
            return Task.TILL;
        }
        return null;
    }

    private static boolean nearWater(WorkContext c, BlockPos p) {
        for (BlockPos n : BlockPos.betweenClosed(p.offset(-4, 0, -4), p.offset(4, 1, 4))) {
            if (c.level.getFluidState(n).is(FluidTags.WATER)) return true;
        }
        return false;
    }

    private void work(WorkContext c) {
        BlockPos ground = task == Task.TILL || task == Task.SOW ? target : target.below();
        if (taskFor(c, ground, c.count(FarmerJob::isSeed) > 0) != task) {
            target = null;
            return;
        }
        c.status(switch (task) {
            case HARVEST -> "Harvesting";
            case SOW -> "Sowing";
            case TILL -> "Tilling";
            case CLEAR -> "Weeding";
        });
        if (!c.walkTo(target, 3.0)) return;
        c.lookAt(target);
        if (++timer < 10) return;
        c.swing();
        switch (task) {
            case HARVEST -> {
                BlockState crop = c.level.getBlockState(target);
                c.breakBlock(target, ItemStack.EMPTY, true);
                ItemStack seed = c.take(s -> s.is(crop.getBlock().asItem()), 1);
                if (!seed.isEmpty()) c.placeBlock(target, crop.getBlock().defaultBlockState());
            }
            case SOW -> {
                ItemStack seed = bestSeed(c);
                if (seed.getItem() instanceof BlockItem bi) {
                    c.take(s -> s.is(seed.getItem()), 1);
                    c.placeBlock(target.above(), bi.getBlock().defaultBlockState());
                }
            }
            case TILL -> {
                c.level.setBlock(target, Blocks.FARMLAND.defaultBlockState(), 3);
                c.level.playSound(null, target, SoundEvents.HOE_TILL, SoundSource.BLOCKS, 1.0F, 1.0F);
            }
            case CLEAR -> c.breakBlock(target, ItemStack.EMPTY, true);
        }
        target = null;
    }

    /** The seed the farmer has most of, so fields follow what the town stocks. */
    private static ItemStack bestSeed(WorkContext c) {
        ItemStack best = ItemStack.EMPTY;
        int bestCount = 0;
        for (int i = 0; i < c.inv().getSlots(); i++) {
            ItemStack s = c.inv().getStackInSlot(i);
            if (!isSeed(s)) continue;
            int n = c.count(o -> o.is(s.getItem()));
            if (n > bestCount) {
                bestCount = n;
                best = s;
            }
        }
        return best;
    }

    @Override
    public void stop(WorkContext c) {
        target = null;
    }
}
