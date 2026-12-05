package io.github.knap43.township.worker;

import io.github.knap43.township.TownshipRegistry;
import io.github.knap43.township.town.TownHallBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

/**
 * Keeps the peace, day and night: patrols the town, fights monsters that come near, and turns on
 * anyone who has struck one of the town's people. Between fights it arms itself with the best
 * sword or axe and armour in the stockpile and returns what it has outgrown.
 */
public final class GuardJob implements JobBehavior {
    /** How far a guard sees trouble. */
    private static final double SIGHT = 16;
    /** How far from the hall a guard will give chase. */
    private static final double LEASH = 72;
    private static final int PATROL = 32;
    /** How long someone who struck a townsperson stays an enemy of the town. */
    private static final long GRUDGE = 1200;

    @Nullable
    private LivingEntity target;
    private long nextScan, readyAt, patrolUntil, nextGearCheck;
    private int repath;
    @Nullable
    private BlockPos patrol;
    private boolean arming;

    @Override
    public void tick(WorkContext c) {
        GuardGear.equipFromSatchel(c);
        long now = c.now();
        if (now >= nextScan) {
            nextScan = now + 10;
            if (target == null || !valid(c, target)) target = findTarget(c);
        }
        if (target != null && valid(c, target)) {
            fight(c, target);
            return;
        }
        target = null;

        if (!arming && now >= nextGearCheck) {
            nextGearCheck = now + 600;
            arming = c.town.findContaining(c.level, c.villager.position(), s -> GuardGear.isUpgrade(c.villager, s)) != null;
        }
        if (arming) {
            c.status("Arming at the stockpile");
            WorkContext.Trip trip = c.fetchAny(s -> GuardGear.isUpgrade(c.villager, s), 1);
            if (trip == WorkContext.Trip.BUSY) return;
            arming = false;
        }
        if (c.count(s -> true) > 0 && c.deposit(s -> false) == WorkContext.Trip.BUSY) return;
        patrol(c);
    }

    @Override
    public void stop(WorkContext c) {
        c.villager.getNavigation().stop();
        target = null;
        GuardGear.unequip(c);
    }

    // ---- fighting --------------------------------------------------------------------------

    private boolean valid(WorkContext c, LivingEntity e) {
        return e.isAlive() && !e.isRemoved() && e.level() == c.level && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(e)
                && e.distanceToSqr(c.villager) < SIGHT * SIGHT * 2.25
                && e.distanceToSqr(c.town.getBlockPos().getCenter()) < LEASH * LEASH;
    }

    @Nullable
    private LivingEntity findTarget(WorkContext c) {
        Villager v = c.villager;
        long now = c.now();
        AABB box = v.getBoundingBox().inflate(SIGHT, 8, SIGHT);
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity e : c.level.getEntitiesOfClass(LivingEntity.class, box, e -> e != v)) {
            if (!valid(c, e) || !(c.town.isHostile(e, now) || isThreat(e)) || !v.hasLineOfSight(e)) continue;
            double d = e.distanceToSqr(v);
            if (d < bestDist) {
                best = e;
                bestDist = d;
            }
        }
        return best;
    }

    /**
     * Monsters, but not creepers, which would blow the town apart, nor neutral creatures such as
     * endermen and zombified piglins that have picked no fight.
     */
    private static boolean isThreat(LivingEntity e) {
        if (!(e instanceof Enemy) || !(e instanceof Mob mob) || e instanceof Creeper) return false;
        return !(e instanceof NeutralMob) || mob.getTarget() != null;
    }

    private void fight(WorkContext c, LivingEntity target) {
        Villager v = c.villager;
        c.status("Fighting " + target.getName().getString());
        v.getLookControl().setLookAt(target, 30.0F, 30.0F);
        double reach = 2.0 + target.getBbWidth() / 2.0;
        double dist = v.distanceToSqr(target);
        if (dist > reach * reach) {
            if (repath-- <= 0 || v.getNavigation().isDone()) {
                repath = 10;
                v.getNavigation().moveTo(target, 0.75);
            }
            return;
        }
        v.getNavigation().stop();
        if (c.now() < readyAt || !v.hasLineOfSight(target)) return;
        readyAt = c.now() + 16;
        ItemStack weapon = v.getMainHandItem();
        DamageSource source = c.level.damageSources().mobAttack(v);
        float damage = EnchantmentHelper.modifyDamage(c.level, weapon, target, source, 1.0F + (float) GuardGear.damage(weapon));
        c.swing();
        if (target.hurt(source, damage)) {
            target.knockback(0.4, v.getX() - target.getX(), v.getZ() - target.getZ());
            EnchantmentHelper.doPostAttackEffects(c.level, target, source);
        }
    }

    // ---- patrolling ------------------------------------------------------------------------

    private void patrol(WorkContext c) {
        Villager v = c.villager;
        long now = c.now();
        if (patrol == null || now >= patrolUntil) {
            patrol = pickPatrolPoint(c);
            patrolUntil = now + 300 + v.getRandom().nextInt(300);
            repath = 0;
        }
        if (patrol == null) {
            c.idleAt(c.town.getBlockPos());
            c.status("Keeping watch");
            return;
        }
        if (v.distanceToSqr(Vec3.atBottomCenterOf(patrol)) > 4.0) {
            c.status("On patrol");
            if (repath-- <= 0 || v.getNavigation().isDone()) {
                repath = 40;
                if (!v.getNavigation().moveTo(patrol.getX() + 0.5, patrol.getY(), patrol.getZ() + 0.5, 0.5)) patrol = null;
            }
        } else {
            c.status("Keeping watch");
            if (v.tickCount % 60 == 0) {
                v.getLookControl().setLookAt(v.getX() + v.getRandom().nextGaussian() * 6, v.getEyeY(), v.getZ() + v.getRandom().nextGaussian() * 6);
            }
        }
    }

    @Nullable
    private static BlockPos pickPatrolPoint(WorkContext c) {
        BlockPos hall = c.town.getBlockPos();
        for (int i = 0; i < 6; i++) {
            int x = hall.getX() + c.villager.getRandom().nextInt(PATROL * 2 + 1) - PATROL;
            int z = hall.getZ() + c.villager.getRandom().nextInt(PATROL * 2 + 1) - PATROL;
            if (!c.level.hasChunkAt(new BlockPos(x, hall.getY(), z))) continue;
            BlockPos p = new BlockPos(x, c.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (Math.abs(p.getY() - hall.getY()) > 16 || !c.level.getFluidState(p.below()).isEmpty()) continue;
            return p;
        }
        return null;
    }

    // ---- raising the alarm -----------------------------------------------------------------

    /**
     * Someone struck a villager: every town that villager works for, or whose guards stand within
     * sight, holds it against the attacker for a while. A town's owner may cuff their own people.
     */
    public static void alarm(ServerLevel level, Villager victim, @Nullable Entity attacker) {
        if (!(attacker instanceof LivingEntity enemy) || attacker instanceof IronGolem) return;
        // Villagers do not fall out among themselves, but a soldier striking one is an enemy like any other.
        if (attacker instanceof Villager v && !(v.hasData(TownshipRegistry.WORKER) && v.getData(TownshipRegistry.WORKER).job == Job.SOLDIER)) return;
        Set<BlockPos> halls = new HashSet<>();
        if (victim.hasData(TownshipRegistry.WORKER) && victim.getData(TownshipRegistry.WORKER).hired()) {
            halls.add(victim.getData(TownshipRegistry.WORKER).hall);
        }
        for (Villager v : level.getEntitiesOfClass(Villager.class, victim.getBoundingBox().inflate(SIGHT * 2),
                w -> w.hasData(TownshipRegistry.WORKER) && w.getData(TownshipRegistry.WORKER).job.armed()
                        && w.getData(TownshipRegistry.WORKER).hired())) {
            halls.add(v.getData(TownshipRegistry.WORKER).hall);
        }
        long until = level.getGameTime() + GRUDGE;
        for (BlockPos pos : halls) {
            if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof TownHallBlockEntity town)) continue;
            if (enemy instanceof Player p && p.getUUID().equals(town.owner())) continue;
            town.markHostile(enemy.getUUID(), until);
        }
    }
}
