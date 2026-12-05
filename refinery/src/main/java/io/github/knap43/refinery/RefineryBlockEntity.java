package io.github.knap43.refinery;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * The refinery's workings: cobblestone goes in the input slot, and every {@link #REFINE_TIME} ticks,
 * while the structure stands, enough of it for one item of the chosen {@link RefineryMode} turns
 * into that item in the output slot. Hoppers feed cobblestone in from the top and sides and draw
 * the output from below.
 */
public final class RefineryBlockEntity extends BaseContainerBlockEntity implements WorldlyContainer {
    public static final int INPUT = 0;
    public static final int OUTPUT = 1;
    public static final int REFINE_TIME = 200;
    private static final int[] INPUT_SLOTS = {INPUT};
    private static final int[] OUTPUT_SLOTS = {OUTPUT};
    private static final int STRUCTURE_CHECK_INTERVAL = 20;

    private NonNullList<ItemStack> items = NonNullList.withSize(2, ItemStack.EMPTY);
    private RefineryMode mode = RefineryMode.COAL;
    private int progress;
    private boolean formed;
    private int checkCooldown;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> progress;
                case 1 -> mode.ordinal();
                case 2 -> formed ? 1 : 0;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
            switch (index) {
                case 0 -> progress = value;
                case 1 -> mode = RefineryMode.byId(value);
                case 2 -> formed = value != 0;
                default -> {
                }
            }
        }

        @Override
        public int getCount() {
            return 3;
        }
    };

    public RefineryBlockEntity(BlockPos pos, BlockState state) {
        super(Refinery.CONTROLLER_ENTITY.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, RefineryBlockEntity refinery) {
        if (--refinery.checkCooldown <= 0) {
            refinery.checkCooldown = STRUCTURE_CHECK_INTERVAL;
            refinery.formed = RefineryStructure.isFormed(level, pos, state.getValue(RefineryControllerBlock.FACING));
        }

        boolean working = refinery.formed && refinery.canRefine();
        if (working) {
            if (++refinery.progress >= REFINE_TIME) {
                refinery.progress = 0;
                refinery.refine();
            }
            refinery.setChanged();
        } else if (refinery.progress > 0) {
            refinery.progress = Math.max(0, refinery.progress - 2);
            refinery.setChanged();
        }

        if (state.getValue(RefineryControllerBlock.LIT) != working) {
            level.setBlock(pos, state.setValue(RefineryControllerBlock.LIT, working), 3);
        }
    }

    private boolean canRefine() {
        ItemStack input = items.get(INPUT);
        if (!input.is(Items.COBBLESTONE) || input.getCount() < mode.cost) {
            return false;
        }
        ItemStack output = items.get(OUTPUT);
        return output.isEmpty() || output.is(mode.result) && output.getCount() < output.getMaxStackSize();
    }

    private void refine() {
        items.get(INPUT).shrink(mode.cost);
        ItemStack output = items.get(OUTPUT);
        if (output.isEmpty()) {
            items.set(OUTPUT, new ItemStack(mode.result));
        } else {
            output.grow(1);
        }
    }

    /** Switches between coal and iron; the batch under way starts over. */
    public void cycleMode() {
        mode = mode.next();
        progress = 0;
        setChanged();
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items = NonNullList.withSize(getContainerSize(), ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
        mode = RefineryMode.byId(tag.getInt("Mode"));
        progress = tag.getInt("Progress");
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
        tag.putInt("Mode", mode.ordinal());
        tag.putInt("Progress", progress);
    }

    @Override
    protected Component getDefaultName() {
        return Component.translatable("container.refinery.refinery");
    }

    @Override
    protected AbstractContainerMenu createMenu(int containerId, Inventory inventory) {
        return new RefineryMenu(containerId, inventory, this, data);
    }

    @Override
    protected NonNullList<ItemStack> getItems() {
        return items;
    }

    @Override
    protected void setItems(NonNullList<ItemStack> items) {
        this.items = items;
    }

    @Override
    public int getContainerSize() {
        return items.size();
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot == INPUT && stack.is(Items.COBBLESTONE);
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? OUTPUT_SLOTS : INPUT_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction side) {
        return canPlaceItem(slot, stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return slot == OUTPUT;
    }
}
