package io.github.knap43.township.worker;

import net.minecraft.tags.FluidTags;

import io.github.knap43.township.TownshipRegistry;
import io.github.knap43.township.town.TownHallBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;

/**
 * Drives hired villagers. During working hours it stands in for the villager's own brain; at
 * night, in danger or in a raid it hands control back so the villager sleeps, flees and gossips
 * as usual.
 */
public final class WorkerAI {
    /** Working hours end a little before villagers head to bed. */
    private static final long WORK_END = 11800;

    private WorkerAI() {
    }

    /** @return true if the worker was driven this tick and the villager brain must not run. */
    public static boolean tick(Villager villager, ServerLevel level) {
        if (!villager.hasData(TownshipRegistry.WORKER)) return false;
        WorkerData data = villager.getData(TownshipRegistry.WORKER);
        if (data.hall == null) return false;
        if (villager.tickCount % 20 == 0) {
            Professions.hold(villager, data, level);
            Professions.sendOutfit(villager, data);
        }

        TownHallBlockEntity town = null;
        if (level.isLoaded(data.hall)) {
            if (level.getBlockEntity(data.hall) instanceof TownHallBlockEntity t) {
                town = t;
            } else {
                dismiss(villager, data, level);
                return false;
            }
        }
        // A soldier out in the field answers to its leader, whether or not its town is loaded.
        if (data.job == Job.SOLDIER && data.order != SoldierOrder.GARRISON && !villager.isBaby()) {
            return Soldiers.tick(villager, data, level, town);
        }
        if (town == null || villager.isBaby() || villager.isSleeping()) return release(villager, data, level);
        // A builder out along a railway keeps the land around it loaded, day and night, and the town
        // remembers where it is, so it can be found again after the town was left.
        if (data.job == Job.BUILDER && villager.tickCount % 20 == 0) town.noteAway(villager, level);
        if (data.job == Job.NONE) {
            data.status = "Waiting for a job";
            return release(villager, data, level);
        }
        // Guards keep the watch through the night and stand their ground when danger comes.
        boolean guard = data.job.armed();
        if (!guard && level.getDayTime() % 24000L >= WORK_END) {
            data.status = "Off duty for the night";
            return release(villager, data, level);
        }
        if (!guard && inDanger(villager, data, level)) {
            data.status = "Taking cover";
            return release(villager, data, level);
        }
        // The villager's own brain, which would keep it afloat, is idle while it works: swim as it would.
        swim(villager);
        if (villager.isTrading()) {
            villager.getNavigation().stop();
            data.status = "Trading";
            return true;
        }

        // A worker eats once a day before it starts, and will not work on an empty stomach.
        long today = level.getDayTime() / 24000L;
        if (data.fedDay != today) {
            if (level.getGameTime() >= data.nextMealTry) {
                if (Meals.eat(villager, data, level, town)) data.fedDay = today;
                else {
                    data.nextMealTry = level.getGameTime() + 100;
                    town.warnHungry(level);
                }
            }
            if (data.fedDay != today) {
                data.status = "Hungry: no food in storage";
                return release(villager, data, level);
            }
        }

        takeControl(villager, data, level);
        if (data.behavior == null || data.behaviorJob != data.job) {
            if (data.behavior != null && data.context != null) data.behavior.stop(data.context);
            data.behavior = data.job.create();
            data.behaviorJob = data.job;
        }
        if (data.context == null) data.context = new WorkContext();
        WorkContext ctx = data.context;
        ctx.bind(villager, level, town, data);
        if (data.behavior != null) data.behavior.tick(ctx);
        ctx.afterTick();
        return true;
    }

    /** Pauses the villager's own mind, so the job can drive it. */
    static void takeControl(Villager villager, WorkerData data, ServerLevel level) {
        if (data.controlling) return;
        data.controlling = true;
        villager.getBrain().stopAll(level, villager);
        villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        villager.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
        villager.getBrain().eraseMemory(MemoryModuleType.PATH);
        villager.getNavigation().stop();
        if (!data.job.armed()) villager.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
    }

    /** Keeps a worker afloat while its own mind, which would, is paused. */
    static void swim(Villager villager) {
        if ((villager.isInWater() && villager.getFluidHeight(FluidTags.WATER) > villager.getFluidJumpThreshold())
                || villager.isInLava()) {
            if (villager.getRandom().nextFloat() < 0.8F) villager.getJumpControl().jump();
        }
    }

    private static boolean release(Villager villager, WorkerData data, ServerLevel level) {
        if (data.controlling) {
            data.controlling = false;
            if (data.behavior != null && data.context != null) data.behavior.stop(data.context);
            data.behavior = null;
            villager.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            villager.getNavigation().stop();
            // The villager's own mind was paused mid-thought while it worked: clear where it was
            // walking and looking, and restart its routines so it takes up ordinary village life.
            var brain = villager.getBrain();
            brain.eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
            brain.eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.LOOK_TARGET);
            brain.eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.PATH);
            brain.eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
            villager.refreshBrain(level);
        }
        return false;
    }

    private static boolean inDanger(Villager villager, WorkerData data, ServerLevel level) {
        long now = level.getGameTime();
        if (villager.getLastHurtByMob() != null && villager.tickCount - villager.getLastHurtByMobTimestamp() < 200) {
            data.dangerUntil = now + 100;
        } else if (villager.tickCount % 20 == 0) {
            boolean monsters = !level.getEntitiesOfClass(Monster.class, villager.getBoundingBox().inflate(10, 4, 10),
                    m -> m.isAlive() && !m.isNoAi()).isEmpty();
            if (monsters || level.isRaided(villager.blockPosition())) data.dangerUntil = now + 100;
        }
        return now < data.dangerUntil;
    }

    /** Lets a villager go: its satchel spills and it becomes an ordinary villager again. */
    public static void dismiss(Villager villager, WorkerData data, ServerLevel level) {
        // Released first, so a guard packs its weapon and armour into the satchel before it spills.
        release(villager, data, level);
        for (int i = 0; i < data.inventory.getSlots(); i++) {
            ItemStack s = data.inventory.getStackInSlot(i);
            if (!s.isEmpty()) villager.spawnAtLocation(s.copy());
            data.inventory.setStackInSlot(i, ItemStack.EMPTY);
        }
        villager.removeData(TownshipRegistry.WORKER);
        Professions.restore(villager, data, level);
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayersTrackingEntity(villager,
                new io.github.knap43.township.network.TownshipNetwork.WorkerOutfit(villager.getUUID(), ""));
    }
}
