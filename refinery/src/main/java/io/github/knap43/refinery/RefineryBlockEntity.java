package io.github.knap43.refinery;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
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
 * The refinery's workings: cobblestone goes in the nine input slots, and every {@link #REFINE_TIME} ticks,
 * while the structure stands, enough of it for one item of the chosen {@link RefineryMode} turns
 * into that item in the output slot. Hoppers feed cobblestone in from the top and sides and draw
 * the output from below.
 */
public final class RefineryBlockEntity extends BaseContainerBlockEntity implements WorldlyContainer {
    public static final int INPUT_COUNT = 9;
    public static final int OUTPUT_COUNT = 9;
    public static final int SLOT_COUNT = INPUT_COUNT + OUTPUT_COUNT;
    public static final int REFINE_TIME = 200;
    private static final int[] INPUT_SLOTS = java.util.stream.IntStream.range(0, INPUT_COUNT).toArray();
    private static final int[] OUTPUT_SLOTS = java.util.stream.IntStream.range(INPUT_COUNT, SLOT_COUNT).toArray();
    private static final int STRUCTURE_CHECK_INTERVAL = 20;

    private NonNullList<ItemStack> items = NonNullList.withSize(SLOT_COUNT, ItemStack.EMPTY);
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

    /** Chimney smoke from the hollow centre while the refinery works, like a campfire's. */
    public static void clientTick(Level level, BlockPos pos, BlockState state, RefineryBlockEntity refinery) {
        if (!state.getValue(RefineryControllerBlock.LIT)) {
            return;
        }
        RandomSource random = level.random;
        if (random.nextFloat() < 0.11F) {
            BlockPos centre = pos.relative(state.getValue(RefineryControllerBlock.FACING).getOpposite());
            for (int i = 0; i < random.nextInt(2) + 2; i++) {
                level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true,
                        centre.getX() + 0.5 + random.nextDouble() / 3.0 * (random.nextBoolean() ? 1 : -1),
                        centre.getY() + 1.5 + random.nextDouble(),
                        centre.getZ() + 0.5 + random.nextDouble() / 3.0 * (random.nextBoolean() ? 1 : -1),
                        0.0, 0.07, 0.0);
            }
        }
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
        int cobblestone = 0;
        for (int slot = 0; slot < INPUT_COUNT; slot++) {
            if (items.get(slot).is(Items.COBBLESTONE)) {
                cobblestone += items.get(slot).getCount();
            }
        }
        if (cobblestone < mode.cost) {
            return false;
        }
        return outputSlotFor(mode.result) >= 0;
    }

    /** The output slot the next item goes into: a stack of it with room left first, else an empty slot; -1 if full. */
    private int outputSlotFor(net.minecraft.world.item.Item result) {
        int empty = -1;
        for (int slot = INPUT_COUNT; slot < SLOT_COUNT; slot++) {
            ItemStack output = items.get(slot);
            if (output.is(result) && output.getCount() < output.getMaxStackSize()) {
                return slot;
            }
            if (output.isEmpty() && empty < 0) {
                empty = slot;
            }
        }
        return empty;
    }

    private void refine() {
        int owed = mode.cost;
        for (int slot = INPUT_COUNT - 1; slot >= 0 && owed > 0; slot--) {
            ItemStack input = items.get(slot);
            if (input.is(Items.COBBLESTONE)) {
                int taken = Math.min(owed, input.getCount());
                input.shrink(taken);
                owed -= taken;
            }
        }
        int slot = outputSlotFor(mode.result);
        if (items.get(slot).isEmpty()) {
            items.set(slot, new ItemStack(mode.result));
        } else {
            items.get(slot).grow(1);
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
        return slot < INPUT_COUNT && stack.is(Items.COBBLESTONE);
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
        return slot >= INPUT_COUNT;
    }
}
