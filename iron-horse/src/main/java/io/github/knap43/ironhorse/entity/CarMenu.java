package io.github.knap43.ironhorse.entity;

import io.github.knap43.ironhorse.IHRegistry;
import io.github.knap43.ironhorse.IronHorse;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** The cab of a locomotive or the bunker of a tender: coal, a slot to pour water buckets into, and gauges. */
public final class CarMenu extends AbstractContainerMenu {
    public static final int WIDTH = 176, HEIGHT = 186;
    @Nullable
    public final TrainCar car;
    public final CarKind kind;
    private final Container container;

    public CarMenu(int id, Inventory inv, TrainCar car) {
        this(id, inv, car, car.kind, car.inventory);
    }

    public static CarMenu client(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        int entityId = buf.readVarInt();
        TrainCar car = inv.player.level().getEntity(entityId) instanceof TrainCar c ? c : null;
        CarKind kind = car == null ? CarKind.LOCOMOTIVE : car.kind;
        return new CarMenu(id, inv, car, kind, new SimpleContainer(kind.slots));
    }

    private CarMenu(int id, Inventory inv, @Nullable TrainCar car, CarKind kind, Container container) {
        super(IHRegistry.CAR_MENU.get(), id);
        this.car = car;
        this.kind = kind;
        this.container = container;
        if (kind == CarKind.TENDER) {
            for (int i = 0; i < 9; i++) addSlot(new FuelSlot(container, i, 8 + i * 18, 72));
            addSlot(new WaterSlot(container, 9, 152, 20));
        } else {
            addSlot(new FuelSlot(container, 0, 26, 72));
            addSlot(new WaterSlot(container, 1, 152, 20));
        }
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c + r * 9 + 9, 8 + c * 18, 104 + r * 18));
        for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c, 8 + c * 18, 162));
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int own = container.getContainerSize();
        if (index < own) {
            if (!moveItemStackTo(stack, own, slots.size(), true)) return ItemStack.EMPTY;
        } else if (stack.is(Items.WATER_BUCKET)) {
            if (!moveItemStackTo(stack, own - 1, own, false)) return ItemStack.EMPTY;
        } else if (stack.is(IronHorse.FUEL)) {
            if (!moveItemStackTo(stack, 0, own - 1, false)) return ItemStack.EMPTY;
        } else {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return car == null || (car.isAlive() && player.distanceToSqr(car) < 16 * 16);
    }

    private static final class FuelSlot extends Slot {
        FuelSlot(Container c, int i, int x, int y) {
            super(c, i, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return stack.is(IronHorse.FUEL);
        }
    }

    private static final class WaterSlot extends Slot {
        WaterSlot(Container c, int i, int x, int y) {
            super(c, i, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return stack.is(Items.WATER_BUCKET);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }
}
