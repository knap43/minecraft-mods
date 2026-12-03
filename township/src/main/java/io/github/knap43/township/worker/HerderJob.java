package io.github.knap43.township.worker;

import io.github.knap43.township.town.WorkSite;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps the pasture's herds: shears sheep, feeds pairs to breed while a herd is small, and takes
 * the surplus for meat once a herd grows too large. Named, tamed, leashed animals and horses are
 * left alone.
 */
final class HerderJob implements JobBehavior {
    static final int BREED_BELOW = 6;
    static final int CULL_ABOVE = 10;
    private static final Item[] FEEDS = {Items.WHEAT, Items.WHEAT_SEEDS, Items.CARROT, Items.POTATO,
            Items.BEETROOT, Items.BEETROOT_SEEDS, Items.DANDELION, Items.MELON_SEEDS, Items.PUMPKIN_SEEDS};

    private enum Task { SHEAR, FEED, CULL }

    private Animal target;
    private Task task;
    private int cooldown;

    @Override
    public void tick(WorkContext c) {
        WorkSite site = c.site();
        if (site == null) {
            c.hold(Job.HERDER.tool());
            c.status("No pasture assigned");
            c.idleAt(c.town.getBlockPos());
            return;
        }
        AABB area = WorkContext.aabb(site.volume());
        if (target != null) {
            work(c, area);
            return;
        }
        c.hold(Job.HERDER.tool());
        if (c.nearlyFull() && c.deposit(HerderJob::keep) != WorkContext.Trip.DONE) return;
        if (c.collectItems(area)) return;
        if (cooldown-- > 0) {
            c.idleAt(site.center());
            return;
        }
        pick(c, area);
        if (target == null) {
            WorkContext.Trip trip = c.deposit(HerderJob::keep);
            if (trip == WorkContext.Trip.BUSY) return;
            cooldown = 80;
            if (trip == WorkContext.Trip.EMPTY) return;
            c.status("Minding the herd");
        }
    }

    private static boolean keep(ItemStack s) {
        for (Item f : FEEDS) if (s.is(f)) return s.getCount() <= 32;
        return false;
    }

    static boolean managed(Animal a) {
        return a.isAlive() && !(a instanceof TamableAnimal) && !(a instanceof AbstractHorse)
                && !a.hasCustomName() && !a.isLeashed();
    }

    private void pick(WorkContext c, AABB area) {
        List<Animal> animals = c.level.getEntitiesOfClass(Animal.class, area, HerderJob::managed);
        Map<EntityType<?>, Integer> adults = new HashMap<>();
        for (Animal a : animals) if (!a.isBaby()) adults.merge(a.getType(), 1, Integer::sum);

        for (Animal a : animals) {
            if (a instanceof Sheep sheep && sheep.readyForShearing()) {
                set(a, Task.SHEAR);
                return;
            }
        }
        for (Animal a : animals) {
            if (adults.getOrDefault(a.getType(), 0) > CULL_ABOVE && !a.isBaby()) {
                set(a, Task.CULL);
                return;
            }
        }
        // Breed: prefer finding a partner for an animal already in love.
        Animal pick = null;
        for (Animal a : animals) {
            if (a.isBaby() || a.getAge() != 0 || !a.canFallInLove()) continue;
            int n = adults.getOrDefault(a.getType(), 0);
            if (n < 2 || n >= BREED_BELOW) continue;
            boolean partnerWaiting = animals.stream().anyMatch(o -> o != a && o.getType() == a.getType() && o.isInLove());
            if (pick == null || partnerWaiting) pick = a;
            if (partnerWaiting) break;
        }
        if (pick != null) {
            Animal animal = pick;
            if (c.count(animal::isFood) == 0) {
                WorkContext.Trip trip = c.fetchAny(animal::isFood, 16);
                if (trip == WorkContext.Trip.BUSY) return;
                if (trip == WorkContext.Trip.EMPTY) return;
            }
            set(animal, Task.FEED);
        }
    }

    private void set(Animal a, Task t) {
        target = a;
        task = t;
    }

    private void work(WorkContext c, AABB area) {
        if (!target.isAlive() || !area.contains(target.position())) {
            target = null;
            return;
        }
        switch (task) {
            case SHEAR -> {
                c.hold(new ItemStack(Items.SHEARS));
                c.status("Shearing sheep");
            }
            case FEED -> {
                ItemStack food = c.peek(target::isFood);
                c.hold(food.isEmpty() ? new ItemStack(Items.WHEAT) : food);
                c.status("Feeding the herd");
            }
            case CULL -> {
                c.hold(new ItemStack(Items.IRON_AXE));
                c.status("Thinning the herd");
            }
        }
        if (!c.walkTo(target.blockPosition(), 2.6)) return;
        c.villager.getLookControl().setLookAt(target);
        c.swing();
        switch (task) {
            case SHEAR -> {
                if (target instanceof Sheep sheep && sheep.readyForShearing()) {
                    c.giveAll(sheep.onSheared(null, new ItemStack(Items.SHEARS), c.level, sheep.blockPosition()));
                }
            }
            case FEED -> {
                if (target.canFallInLove() && target.getAge() == 0) {
                    ItemStack food = c.take(target::isFood, 1);
                    if (!food.isEmpty()) target.setInLove(null);
                }
            }
            case CULL -> target.hurt(c.level.damageSources().mobAttack(c.villager), Float.MAX_VALUE);
        }
        target = null;
    }

    @Override
    public void stop(WorkContext c) {
        target = null;
    }
}
