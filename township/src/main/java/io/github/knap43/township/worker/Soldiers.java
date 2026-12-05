package io.github.knap43.township.worker;

import io.github.knap43.township.TownshipRegistry;
import io.github.knap43.township.town.TownHallBlockEntity;
import io.github.knap43.township.town.TownIndex;
import io.github.knap43.township.town.Tickets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Soldiers in the field. A soldier at home keeps the town as a guard does; called out, it follows
 * its town's owner and fights whatever the owner fights: monsters, and anyone who strikes the owner,
 * is struck by the owner, or strikes the soldier. Told to hold, it stands its ground where it was
 * told; sent home, it marches back to town. It eats a meal a day like any worker, carrying a few
 * days' rations from the stockpile, and a hungry soldier will not fight.
 */
public final class Soldiers {
    private static final double SIGHT = 16;
    /** How far from its leader, or the place it holds, a soldier gives chase. */
    private static final double LEASH = 24;
    /** Farther from its leader than this, a soldier hurries to catch up; farther still, it is simply there. */
    private static final double HURRY = 10, CATCH_UP = 28;
    /** Meals a soldier carries. */
    static final int RATIONS = 3;
    /** How long a blow given or taken is remembered as a reason to fight. */
    private static final int MEMORY = 200;

    /** What a soldier is doing from tick to tick; not saved. */
    static final class State {
        @Nullable
        LivingEntity target;
        long nextScan, readyAt;
        int repath;
        double bestHomeDist = Double.MAX_VALUE;
        int stuckTicks;
        /** How long the soldier has made no headway towards its post or its leader. */
        int blocked;
        @Nullable
        Vec3 lastPos;
    }

    private Soldiers() {
    }

    /** @return true: a soldier in the field is always driven, never left to its own mind. */
    static boolean tick(Villager villager, WorkerData data, ServerLevel level, @Nullable TownHallBlockEntity town) {
        WorkerAI.takeControl(villager, data, level);
        WorkerAI.swim(villager);
        if (data.soldier == null) data.soldier = new State();
        State st = data.soldier;
        long now = level.getGameTime();

        long today = level.getDayTime() / 24000L;
        if (data.fedDay != today && now >= data.nextMealTry) {
            if (Meals.eat(villager, data, level, town)) data.fedDay = today;
            else data.nextMealTry = now + 200;
        }
        boolean hungry = data.fedDay != today;
        if (town != null && villager.tickCount % 40 == 0 && town.inTown(villager.blockPosition()) && Meals.carried(data) < RATIONS) {
            Meals.provision(data, level, town, RATIONS);
        }

        // The town answers to its owner; if it has changed hands, its soldiers go home to the new one.
        UUID owner = TownIndex.get(level.getServer()).ownerOf(level.dimension().location(), data.hall);
        if (data.leader != null && !data.leader.equals(owner)) {
            data.order = SoldierOrder.HOMEWARD;
            data.leader = null;
        }
        ServerPlayer leader = data.leader == null ? null : level.getServer().getPlayerList().getPlayer(data.leader);
        if (data.order == SoldierOrder.FOLLOW && leader == null) {
            data.order = SoldierOrder.HOLD;
            data.holdAt = villager.blockPosition();
        }
        if (data.order == SoldierOrder.HOMEWARD) {
            homeward(villager, data, level, st, owner, hungry);
            return true;
        }
        if (data.order == SoldierOrder.FOLLOW && leader.level() != level) {
            villager.getNavigation().stop();
            data.status = "Waiting for " + leader.getGameProfile().getName();
            return true;
        }
        if (data.order == SoldierOrder.FOLLOW && villager.distanceToSqr(leader) > CATCH_UP * CATCH_UP) {
            if (teleportNear(villager, level, leader.blockPosition())) st.target = null;
        }

        Vec3 anchor = data.order == SoldierOrder.FOLLOW ? leader.position()
                : Vec3.atBottomCenterOf(data.holdAt == null ? villager.blockPosition() : data.holdAt);
        if (fightIfNeeded(villager, data, level, st, owner, leader, anchor, hungry)) return true;

        if (data.order == SoldierOrder.FOLLOW) {
            data.status = (hungry ? "Hungry: won't fight. " : "") + "Following " + leader.getGameProfile().getName();
            double d = villager.distanceToSqr(leader);
            double gap = 3 + spread(villager);
            if (d > gap * gap) {
                if (unstick(villager, level, st, d, leader.blockPosition())) return true;
                if (st.repath-- <= 0 || villager.getNavigation().isDone()) {
                    st.repath = 10;
                    villager.getNavigation().moveTo(leader, d > HURRY * HURRY ? 0.9 : 0.65);
                }
            } else {
                villager.getNavigation().stop();
                if (villager.tickCount % 40 == 0) villager.getLookControl().setLookAt(leader, 30.0F, 30.0F);
            }
        } else {
            data.status = (hungry ? "Hungry: won't fight. " : "") + "Holding position";
            BlockPos spot = spot(villager, data.holdAt == null ? villager.blockPosition() : data.holdAt);
            double d = villager.distanceToSqr(Vec3.atBottomCenterOf(spot));
            if (d > 2.0) {
                if (unstick(villager, level, st, d, spot)) return true;
                if (st.repath-- <= 0 || villager.getNavigation().isDone()) {
                    st.repath = 20;
                    villager.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0.65);
                }
            } else {
                villager.getNavigation().stop();
                if (villager.tickCount % 80 == 0) {
                    villager.getLookControl().setLookAt(villager.getX() + villager.getRandom().nextGaussian() * 6,
                            villager.getEyeY(), villager.getZ() + villager.getRandom().nextGaussian() * 6);
                }
            }
        }
        return true;
    }

    // ---- fighting ------------------------------------------------------------------------------

    private static boolean fightIfNeeded(Villager v, WorkerData data, ServerLevel level, State st, @Nullable UUID owner,
                                         @Nullable ServerPlayer leader, Vec3 anchor, boolean hungry) {
        if (hungry) {
            st.target = null;
            return false;
        }
        long now = level.getGameTime();
        if (now >= st.nextScan) {
            st.nextScan = now + 10;
            if (st.target == null || !valid(v, level, st.target, owner, anchor)) st.target = findTarget(v, level, owner, leader, anchor);
        }
        if (st.target == null || !valid(v, level, st.target, owner, anchor)) {
            st.target = null;
            return false;
        }
        fight(v, level, st, st.target);
        data.status = "Fighting " + st.target.getName().getString();
        return true;
    }

    private static boolean valid(Villager v, ServerLevel level, LivingEntity e, @Nullable UUID owner, Vec3 anchor) {
        return e.isAlive() && !e.isRemoved() && e.level() == level && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(e)
                && e.distanceToSqr(v) < SIGHT * SIGHT * 2.25 && e.distanceToSqr(anchor) < LEASH * LEASH
                && !friendly(level, e, owner);
    }

    @Nullable
    private static LivingEntity findTarget(Villager v, ServerLevel level, @Nullable UUID owner, @Nullable ServerPlayer leader, Vec3 anchor) {
        // First whoever has come to blows with the soldier or its leader...
        LivingEntity hit = v.getLastHurtByMob();
        if (hit != null && v.tickCount - v.getLastHurtByMobTimestamp() < MEMORY && valid(v, level, hit, owner, anchor)) return hit;
        if (leader != null && leader.level() == level && leader.distanceToSqr(v) < CATCH_UP * CATCH_UP) {
            LivingEntity attacker = leader.getLastHurtByMob();
            if (attacker != null && leader.tickCount - leader.getLastHurtByMobTimestamp() < MEMORY && valid(v, level, attacker, owner, anchor)) return attacker;
            LivingEntity struck = leader.getLastHurtMob();
            if (struck != null && leader.tickCount - leader.getLastHurtMobTimestamp() < MEMORY && valid(v, level, struck, owner, anchor)) return struck;
        }
        // ...then the nearest monster in sight.
        AABB box = v.getBoundingBox().inflate(SIGHT, 8, SIGHT);
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != v && isThreat(e))) {
            if (!valid(v, level, e, owner, anchor) || !v.hasLineOfSight(e)) continue;
            double d = e.distanceToSqr(v);
            if (d < bestDist) {
                best = e;
                bestDist = d;
            }
        }
        return best;
    }

    /** Monsters, but not creepers, nor neutral creatures that have picked no fight. */
    private static boolean isThreat(LivingEntity e) {
        if (!(e instanceof Enemy) || !(e instanceof Mob mob) || e instanceof Creeper) return false;
        return !(e instanceof NeutralMob) || mob.getTarget() != null;
    }

    /** The owner, the owner's people and the owner's pets are never fought. */
    private static boolean friendly(ServerLevel level, LivingEntity e, @Nullable UUID owner) {
        if (owner == null) return false;
        if (e instanceof Player p) return p.getUUID().equals(owner);
        if (e instanceof OwnableEntity pet && owner.equals(pet.getOwnerUUID())) return true;
        if (e instanceof Villager w && w.hasData(TownshipRegistry.WORKER)) {
            WorkerData d = w.getData(TownshipRegistry.WORKER);
            return d.hired() && owner.equals(TownIndex.get(level.getServer()).ownerOf(level.dimension().location(), d.hall));
        }
        return false;
    }

    private static void fight(Villager v, ServerLevel level, State st, LivingEntity target) {
        v.getLookControl().setLookAt(target, 30.0F, 30.0F);
        double reach = 2.0 + target.getBbWidth() / 2.0;
        if (v.distanceToSqr(target) > reach * reach) {
            if (st.repath-- <= 0 || v.getNavigation().isDone()) {
                st.repath = 10;
                v.getNavigation().moveTo(target, 0.85);
            }
            return;
        }
        v.getNavigation().stop();
        long now = level.getGameTime();
        if (now < st.readyAt || !v.hasLineOfSight(target)) return;
        st.readyAt = now + 16;
        ItemStack weapon = v.getMainHandItem();
        DamageSource source = level.damageSources().mobAttack(v);
        float damage = EnchantmentHelper.modifyDamage(level, weapon, target, source, 1.0F + (float) GuardGear.damage(weapon));
        v.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        if (target.hurt(source, damage)) {
            target.knockback(0.4, v.getX() - target.getX(), v.getZ() - target.getZ());
            EnchantmentHelper.doPostAttackEffects(level, target, source);
        }
    }

    // ---- getting about -------------------------------------------------------------------------

    /**
     * Marches back to town. With nobody about to see it go, a soldier far from home is simply there,
     * once its town is loaded to receive it.
     */
    private static void homeward(Villager v, WorkerData data, ServerLevel level, State st, @Nullable UUID owner, boolean hungry) {
        BlockPos hall = data.hall;
        double d = v.distanceToSqr(Vec3.atCenterOf(hall));
        if (d < 24 * 24) {
            data.order = SoldierOrder.GARRISON;
            data.holdAt = null;
            v.getNavigation().stop();
            return;
        }
        Vec3 here = v.position();
        if (fightIfNeeded(v, data, level, st, owner, null, here, hungry)) return;
        data.status = "Marching home";
        boolean watched = level.getNearestPlayer(v, 64) != null;
        if (d < st.bestHomeDist - 1) {
            st.bestHomeDist = d;
            st.stuckTicks = 0;
        } else {
            st.stuckTicks++;
        }
        if (watched && st.stuckTicks < 600) {
            if (st.repath-- <= 0 || v.getNavigation().isDone()) {
                st.repath = 40;
                v.getNavigation().moveTo(hall.getX() + 0.5, hall.getY(), hall.getZ() + 0.5, 0.65);
            }
            return;
        }
        Tickets.keepLoaded(level, hall);
        if (level.isLoaded(hall) && teleportNear(v, level, hall)) {
            st.bestHomeDist = Double.MAX_VALUE;
            st.stuckTicks = 0;
        }
    }

    /**
     * A soldier that has made no headway for ten seconds (shut in behind a door, say: with its own
     * mind set aside it opens none) is moved to where it was going.
     */
    private static boolean unstick(Villager v, ServerLevel level, State st, double dist, BlockPos goal) {
        if (v.tickCount % 20 != 0) return false;
        boolean moved = st.lastPos == null || v.position().distanceToSqr(st.lastPos) > 0.25;
        st.lastPos = v.position();
        st.blocked = moved ? 0 : st.blocked + 20;
        if (st.blocked < 200) return false;
        st.blocked = 0;
        return teleportNear(v, level, goal);
    }

    /** Moves the soldier to a free spot a few blocks from {@code centre}, if there is one. */
    static boolean teleportNear(Villager v, ServerLevel level, BlockPos centre) {
        for (int i = 0; i < 16; i++) {
            int dx = v.getRandom().nextInt(7) - 3, dz = v.getRandom().nextInt(7) - 3;
            if (Math.abs(dx) < 2 && Math.abs(dz) < 2) continue;
            for (int dy = -2; dy <= 2; dy++) {
                BlockPos p = centre.offset(dx, dy, dz);
                if (!level.isLoaded(p)) continue;
                if (level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
                        && level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                        && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                        && level.getFluidState(p).isEmpty()) {
                    v.getNavigation().stop();
                    v.teleportTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
                    return true;
                }
            }
        }
        return false;
    }

    /** Each soldier keeps its own distance, so a squad gathers round rather than on one spot. */
    private static double spread(Villager v) {
        return (v.getUUID().getLeastSignificantBits() & 3);
    }

    /** Where in a held position this soldier stands: a ring round the spot it was given. */
    private static BlockPos spot(Villager v, BlockPos centre) {
        long bits = v.getUUID().getMostSignificantBits();
        double angle = (bits & 0xff) / 256.0 * Math.PI * 2;
        double r = 1 + ((bits >> 8) & 3);
        return centre.offset((int) Math.round(Math.cos(angle) * r), 0, (int) Math.round(Math.sin(angle) * r));
    }
}
