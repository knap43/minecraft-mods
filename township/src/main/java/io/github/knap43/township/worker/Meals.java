package io.github.knap43.township.worker;

import io.github.knap43.township.town.TownHallBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Container;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.HashMap;
import java.util.Map;

/** A worker's daily meal: one food item from its satchel or the town's stockpile. */
final class Meals {
    private Meals() {
    }

    /** Wholesome food: anything edible without ill effects or strange ones. */
    static boolean isMeal(ItemStack stack) {
        FoodProperties food = stack.get(DataComponents.FOOD);
        return food != null && food.effects().isEmpty() && !stack.is(Items.CHORUS_FRUIT) && !stack.is(Items.SUSPICIOUS_STEW);
    }

    /** Meals in the satchel. */
    static int carried(WorkerData data) {
        int n = 0;
        for (int i = 0; i < data.inventory.getSlots(); i++) {
            ItemStack s = data.inventory.getStackInSlot(i);
            if (isMeal(s)) n += s.getCount();
        }
        return n;
    }

    /** Packs meals from the stockpile into the satchel until it carries {@code want}; returns how many it took. */
    static int provision(WorkerData data, ServerLevel level, TownHallBlockEntity town, int want) {
        int took = 0;
        for (BlockPos pos : town.containers(level)) {
            Container c = TownHallBlockEntity.container(level, pos);
            if (c == null) continue;
            for (int i = 0; i < c.getContainerSize() && carried(data) < want; i++) {
                ItemStack s = c.getItem(i);
                if (!isMeal(s)) continue;
                ItemStack taken = c.removeItem(i, Math.min(s.getCount(), want - carried(data)));
                ItemStack rest = net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(data.inventory, taken, false);
                took += taken.getCount() - rest.getCount();
                if (!rest.isEmpty()) {
                    c.setItem(i, rest.copyWithCount(rest.getCount() + c.getItem(i).getCount()));
                    c.setChanged();
                    return took;
                }
                c.setChanged();
            }
            if (carried(data) >= want) break;
        }
        return took;
    }

    /**
     * Eats one meal, from the satchel if it holds one, or else the food the stockpile has most of.
     * Away from a loaded town, {@code town} is null and only the satchel feeds it.
     */
    static boolean eat(Villager villager, WorkerData data, ServerLevel level, @org.jetbrains.annotations.Nullable TownHallBlockEntity town) {
        for (int i = 0; i < data.inventory.getSlots(); i++) {
            if (isMeal(data.inventory.getStackInSlot(i))) {
                ItemStack meal = data.inventory.extractItem(i, 1, false);
                if (!meal.isEmpty()) return eaten(villager, meal);
            }
        }
        if (town == null) return false;
        Map<Item, Integer> stock = new HashMap<>();
        for (BlockPos pos : town.containers(level)) {
            Container c = TownHallBlockEntity.container(level, pos);
            if (c == null) continue;
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                if (isMeal(s)) stock.merge(s.getItem(), s.getCount(), Integer::sum);
            }
        }
        Item choice = null;
        for (Map.Entry<Item, Integer> e : stock.entrySet()) if (choice == null || e.getValue() > stock.get(choice)) choice = e.getKey();
        if (choice == null) return false;
        for (BlockPos pos : town.containers(level)) {
            Container c = TownHallBlockEntity.container(level, pos);
            if (c == null) continue;
            for (int i = 0; i < c.getContainerSize(); i++) {
                if (c.getItem(i).is(choice) && isMeal(c.getItem(i))) {
                    ItemStack meal = c.removeItem(i, 1);
                    c.setChanged();
                    return eaten(villager, meal);
                }
            }
        }
        return false;
    }

    private static boolean eaten(Villager villager, ItemStack meal) {
        villager.playSound(SoundEvents.GENERIC_EAT, 0.8F, 0.9F + villager.getRandom().nextFloat() * 0.2F);
        return !meal.isEmpty();
    }
}
