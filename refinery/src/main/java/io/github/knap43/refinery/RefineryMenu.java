package io.github.knap43.refinery;

import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public final class RefineryMenu extends AbstractContainerMenu {
    public static final int TOGGLE_MODE_BUTTON = 0;

    private final Container container;
    private final ContainerData data;
    @Nullable
    private final RefineryBlockEntity refinery;

    /** Client side: the contents and figures arrive from the server. */
    public RefineryMenu(int containerId, Inventory inventory) {
        this(containerId, inventory, new SimpleContainer(RefineryBlockEntity.SLOT_COUNT), new SimpleContainerData(3), null);
    }

    public RefineryMenu(int containerId, Inventory inventory, RefineryBlockEntity refinery, ContainerData data) {
        this(containerId, inventory, refinery, data, refinery);
    }

    private RefineryMenu(int containerId, Inventory inventory, Container container, ContainerData data,
                         @Nullable RefineryBlockEntity refinery) {
        super(Refinery.MENU.get(), containerId);
        checkContainerSize(container, RefineryBlockEntity.SLOT_COUNT);
        this.container = container;
        this.data = data;
        this.refinery = refinery;

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                addSlot(new Slot(container, col + row * 3, 17 + col * 18, 17 + row * 18) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return container.canPlaceItem(getContainerSlot(), stack);
                    }
                });
            }
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                addSlot(new Slot(container, RefineryBlockEntity.INPUT_COUNT + col + row * 3, 107 + col * 18, 17 + row * 18) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return false;
                    }
                });
            }
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18, 104 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, 8 + col * 18, 162));
        }
        addDataSlots(data);
    }

    public int progress() {
        return data.get(0);
    }

    public RefineryMode mode() {
        return RefineryMode.byId(data.get(1));
    }

    public boolean formed() {
        return data.get(2) != 0;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id == TOGGLE_MODE_BUTTON && refinery != null) {
            refinery.cycleMode();
            return true;
        }
        return false;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        int playerStart = RefineryBlockEntity.SLOT_COUNT;
        int playerEnd = slots.size();

        if (index < playerStart) {
            if (!moveItemStackTo(stack, playerStart, playerEnd, true)) {
                return ItemStack.EMPTY;
            }
            slot.onQuickCraft(stack, original);
        } else if (container.canPlaceItem(0, stack)) {
            if (!moveItemStackTo(stack, 0, RefineryBlockEntity.INPUT_COUNT, false)) {
                return ItemStack.EMPTY;
            }
        } else if (index < playerEnd - 9) {
            if (!moveItemStackTo(stack, playerEnd - 9, playerEnd, false)) {
                return ItemStack.EMPTY;
            }
        } else if (!moveItemStackTo(stack, playerStart, playerEnd - 9, false)) {
            return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        if (stack.getCount() == original.getCount()) {
            return ItemStack.EMPTY;
        }
        slot.onTake(player, stack);
        return original;
    }

    @Override
    public boolean stillValid(Player player) {
        return container.stillValid(player);
    }
}
