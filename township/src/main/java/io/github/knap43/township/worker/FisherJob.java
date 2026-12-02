package io.github.knap43.township.worker;

import io.github.knap43.township.town.WorkSite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

/** Casts into open water at its fishing spot and lands whatever the fishing loot table gives. */
final class FisherJob implements JobBehavior {
    private static final ItemStack ROD = new ItemStack(Items.FISHING_ROD);

    private BlockPos water;
    private int timer, bite;
    private int searchCooldown;

    @Override
    public void tick(WorkContext c) {
        WorkSite site = c.site();
        c.hold(Job.FISHER.tool());
        if (site == null) {
            c.status("No fishing spot assigned");
            c.idleAt(c.town.getBlockPos());
            return;
        }
        if (c.freeSlots() <= 2) {
            if (c.deposit(s -> false) != WorkContext.Trip.DONE) return;
        }
        if (water == null || !isOpenWater(c, water)) {
            if (searchCooldown-- > 0) {
                c.idleAt(site.center());
                return;
            }
            water = findWater(c, site.volume());
            if (water == null) {
                c.status("No open water at the fishing spot");
                searchCooldown = 100;
                return;
            }
            timer = 0;
            bite = 200 + c.villager.getRandom().nextInt(400);
        }
        c.status("Fishing");
        if (!c.walkTo(water, 5.0)) return;
        c.lookAt(water);
        timer++;
        if (timer == 1) {
            c.swing();
            c.level.playSound(null, c.villager.blockPosition(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.NEUTRAL, 0.5F, 0.6F);
        }
        if (timer % 40 == 0) {
            c.level.sendParticles(ParticleTypes.FISHING, water.getX() + 0.5, water.getY() + 1.0, water.getZ() + 0.5, 3, 0.2, 0.0, 0.2, 0.0);
        }
        if (timer >= bite) {
            land(c);
            timer = 0;
            bite = 200 + c.villager.getRandom().nextInt(400);
        }
    }

    private void land(WorkContext c) {
        c.swing();
        Vec3 at = Vec3.atCenterOf(water);
        c.level.sendParticles(ParticleTypes.SPLASH, at.x, at.y + 0.5, at.z, 12, 0.3, 0.1, 0.3, 0.1);
        c.level.playSound(null, water, SoundEvents.FISHING_BOBBER_SPLASH, SoundSource.NEUTRAL, 0.4F, 1.0F);
        LootTable table = c.level.getServer().reloadableRegistries().getLootTable(BuiltInLootTables.FISHING);
        LootParams params = new LootParams.Builder(c.level)
                .withParameter(LootContextParams.ORIGIN, at)
                .withParameter(LootContextParams.TOOL, ROD)
                .withOptionalParameter(LootContextParams.THIS_ENTITY, c.villager)
                .withLuck(0)
                .create(LootContextParamSets.FISHING);
        c.giveAll(table.getRandomItems(params));
    }

    private static boolean isOpenWater(WorkContext c, BlockPos p) {
        return c.level.getFluidState(p).is(FluidTags.WATER) && c.level.getFluidState(p).isSource()
                && c.level.getBlockState(p.above()).isAir();
    }

    private BlockPos findWater(WorkContext c, BoundingBox box) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (!isOpenWater(c, p)) continue;
            // Prefer water a step or two from the shore, where a villager can stand and cast.
            boolean shore = false;
            for (BlockPos n : BlockPos.betweenClosed(p.offset(-2, 0, -2), p.offset(2, 1, 2))) {
                if (!c.level.getBlockState(n).isAir() && c.level.getFluidState(n).isEmpty()) {
                    shore = true;
                    break;
                }
            }
            if (!shore) continue;
            double d = p.distToCenterSqr(c.villager.position()) + c.villager.getRandom().nextInt(16);
            if (d < bestDist) {
                bestDist = d;
                best = p.immutable();
            }
        }
        return best;
    }

    @Override
    public void stop(WorkContext c) {
        water = null;
    }
}
