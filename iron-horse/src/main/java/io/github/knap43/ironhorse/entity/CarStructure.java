package io.github.knap43.ironhorse.entity;

import io.github.knap43.ironhorse.IHRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The blocks a car was built from. Grid positions are in the car's own frame, as if it faced south: x to the
 * car's left, y up from the layer the bogies stand in, z forwards. The track runs under x = 0.
 */
public final class CarStructure {
    public static final int MAX_BLOCKS = 2048, MAX_HALF_WIDTH = 3, MAX_HEIGHT = 16, MAX_LENGTH = 40;
    /** Water each boiler and each tank holds, in millibuckets. */
    public static final int BOILER_WATER = 4000, TANK_WATER = 16000;

    public final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
    /** Saved block entity data, without any items: those are in {@link #containers}. */
    public final Map<BlockPos, CompoundTag> blockEntities = new HashMap<>();
    /** The contents of chests, barrels and other containers on board, while the car runs. */
    public final Map<BlockPos, SimpleContainer> containers = new LinkedHashMap<>();

    public int minX, maxX, minY, maxY, minZ, maxZ;
    /** Grid z of the front and rear bogies. */
    public int bogieFrontZ, bogieRearZ;
    /** The car's middle along its length: halfway between the bogies. */
    public double zMid;
    public int fireboxes, boilers, tanks, regulators;
    /** Seats: regulators (the driver's places) first, then stairs. */
    public final List<BlockPos> seats = new ArrayList<>();
    /** Where smoke leaves, in car space: above the highest block over each firebox. */
    public final List<Vec3> chimneys = new ArrayList<>();
    /** The headlights, by cell. */
    public final List<BlockPos> headlights = new ArrayList<>();

    /** The solid parts of the blocks, in car space; worked out when first needed. */
    @org.jetbrains.annotations.Nullable
    private List<net.minecraft.world.phys.AABB> collision;

    /** The boxes a walker bumps into or stands on, in car space (as {@link #centre} measures). */
    public List<net.minecraft.world.phys.AABB> collisionBoxes() {
        if (collision != null) return collision;
        List<net.minecraft.world.phys.AABB> out = new ArrayList<>();
        Getter g = new Getter(this);
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            var shape = e.getValue().getCollisionShape(g, e.getKey(), net.minecraft.world.phys.shapes.CollisionContext.empty());
            if (shape.isEmpty()) continue;
            Vec3 c = centre(e.getKey());
            for (var box : shape.toAabbs()) out.add(box.move(c.x - 0.5, c.y - 0.5, c.z - 0.5));
        }
        collision = out;
        return out;
    }

    /** Changes one block in place, as when a door is opened; the car keeps its shape and parts. */
    public void setBlock(BlockPos cell, BlockState state) {
        if (!blocks.containsKey(cell)) return;
        blocks.put(cell, state);
        collision = null;
    }

    /** Whether a point in car space lies inside the outline of the block in {@code cell}. */
    public boolean outlineContains(BlockPos cell, Vec3 local) {
        BlockState st = blocks.get(cell);
        if (st == null) return false;
        Vec3 c = centre(cell);
        double x = local.x - (c.x - 0.5), y = local.y - (c.y - 0.5), z = local.z - (c.z - 0.5);
        for (var b : st.getShape(new Getter(this), cell).toAabbs())
            if (x >= b.minX - 0.02 && x <= b.maxX + 0.02 && y >= b.minY - 0.02 && y <= b.maxY + 0.02 && z >= b.minZ - 0.02 && z <= b.maxZ + 0.02) return true;
        return false;
    }

    /** Whether something whose feet are at {@code local} (car space) is on a ladder, a vine or the like. */
    public boolean climbableAt(Vec3 local) {
        BlockPos cell = cellAt(local);
        BlockState st = blocks.get(cell);
        if (st == null) return false;
        if (st.is(net.minecraft.tags.BlockTags.CLIMBABLE)) return true;
        // An open trapdoor over a ladder, facing the same way, carries the ladder on up.
        if (st.getBlock() instanceof net.minecraft.world.level.block.TrapDoorBlock && st.getValue(net.minecraft.world.level.block.TrapDoorBlock.OPEN)) {
            BlockState below = blocks.get(cell.below());
            return below != null && below.is(net.minecraft.world.level.block.Blocks.LADDER)
                    && below.getValue(net.minecraft.world.level.block.LadderBlock.FACING) == st.getValue(net.minecraft.world.level.block.TrapDoorBlock.FACING);
        }
        return false;
    }

    /** The car's blocks as a little world of their own, for blocks whose shape depends on their neighbours. */
    private record Getter(CarStructure s) implements net.minecraft.world.level.BlockGetter {
        @Override
        public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return s.blocks.getOrDefault(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }

        @Override
        public net.minecraft.world.level.material.FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public int getHeight() {
            return 384;
        }

        @Override
        public int getMinBuildHeight() {
            return -64;
        }
    }

    public static boolean isBogie(BlockState s) {
        return s.is(IHRegistry.BOGIE.get());
    }

    public static boolean isSeat(BlockState s) {
        return s.is(IHRegistry.REGULATOR.get()) || s.getBlock() instanceof StairBlock;
    }

    /** Works out everything derived from the blocks. Returns false if the car has fewer than two bogies. */
    public boolean analyse() {
        minX = minY = minZ = Integer.MAX_VALUE;
        maxX = maxY = maxZ = Integer.MIN_VALUE;
        fireboxes = boilers = tanks = regulators = 0;
        collision = null;
        seats.clear();
        chimneys.clear();
        headlights.clear();
        List<BlockPos> bogies = new ArrayList<>(), regs = new ArrayList<>(), stairs = new ArrayList<>(), fires = new ArrayList<>();
        Map<Long, Integer> top = new HashMap<>();
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            BlockPos p = e.getKey();
            BlockState s = e.getValue();
            minX = Math.min(minX, p.getX());
            maxX = Math.max(maxX, p.getX());
            minY = Math.min(minY, p.getY());
            maxY = Math.max(maxY, p.getY());
            minZ = Math.min(minZ, p.getZ());
            maxZ = Math.max(maxZ, p.getZ());
            top.merge(column(p.getX(), p.getZ()), p.getY(), Math::max);
            if (isBogie(s)) bogies.add(p);
            else if (s.is(IHRegistry.FIREBOX.get())) {
                fireboxes++;
                fires.add(p);
            } else if (s.is(IHRegistry.BOILER.get())) boilers++;
            else if (s.is(IHRegistry.WATER_TANK.get())) tanks++;
            else if (s.is(IHRegistry.REGULATOR.get())) {
                regulators++;
                regs.add(p);
            } else if (s.getBlock() instanceof io.github.knap43.ironhorse.block.HeadlightBlock) headlights.add(p);
            else if (s.getBlock() instanceof StairBlock) stairs.add(p);
        }
        Comparator<BlockPos> order = Comparator.<BlockPos>comparingInt(BlockPos::getZ).reversed()
                .thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getY);
        regs.sort(order);
        stairs.sort(order);
        seats.addAll(regs);
        seats.addAll(stairs);
        for (BlockPos f : fires) {
            int y = top.getOrDefault(column(f.getX(), f.getZ()), f.getY());
            chimneys.add(new Vec3(f.getX(), y + 1.1 - Train.RAIL_TOP, f.getZ() - zMidOf(bogies)));
        }
        if (bogies.size() < 2) return false;
        bogieFrontZ = bogies.stream().mapToInt(BlockPos::getZ).max().getAsInt();
        bogieRearZ = bogies.stream().mapToInt(BlockPos::getZ).min().getAsInt();
        zMid = (bogieFrontZ + bogieRearZ) / 2.0;
        return bogieFrontZ - bogieRearZ >= 2;
    }

    private static double zMidOf(List<BlockPos> bogies) {
        if (bogies.isEmpty()) return 0;
        int a = bogies.stream().mapToInt(BlockPos::getZ).max().getAsInt();
        int b = bogies.stream().mapToInt(BlockPos::getZ).min().getAsInt();
        return (a + b) / 2.0;
    }

    private static long column(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    public boolean isEmpty() {
        return blocks.isEmpty();
    }

    public boolean isLocomotive() {
        return fireboxes > 0 && boilers > 0;
    }

    /** How many boilers the fireboxes can keep boiling. */
    public int engines() {
        return Math.min(fireboxes, boilers);
    }

    public int waterCapacity() {
        return boilers * BOILER_WATER + tanks * TANK_WATER;
    }

    /** Fuel slots in the cab: one per firebox, at most a row. */
    public int fuelSlots() {
        return Math.min(9, fireboxes);
    }

    public CarSpec spec() {
        double length = maxZ - minZ + 1;
        return new CarSpec(length, maxZ + 0.5 - bogieFrontZ, bogieRearZ - (minZ - 0.5), 0.5 + blocks.size() * 0.025);
    }

    public double halfWidth() {
        return Math.max(-minX, maxX) + 0.5;
    }

    public double halfLength() {
        return Math.max(maxZ + 0.5 - zMid, zMid - (minZ - 0.5));
    }

    /** Height of the top of the car above the rails. */
    public double top() {
        return maxY + 1 - Train.RAIL_TOP;
    }

    /** The middle of a block in car space (x left, y up from the rail tops, z forwards from the car's middle). */
    public Vec3 centre(BlockPos p) {
        return new Vec3(p.getX(), p.getY() + 0.5 - Train.RAIL_TOP, p.getZ() - zMid);
    }

    /** The grid position holding a point in car space. */
    public BlockPos cellAt(Vec3 local) {
        return BlockPos.containing(local.x + 0.5, local.y + Train.RAIL_TOP, local.z + zMid + 0.5);
    }

    public boolean isDriverSeat(int seat) {
        return seat >= 0 && seat < seats.size() && blocks.get(seats.get(seat)).is(IHRegistry.REGULATOR.get());
    }

    // ---------------------------------------------------------------- saving

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            CompoundTag b = new CompoundTag();
            BlockPos p = e.getKey();
            b.putIntArray("p", new int[]{p.getX(), p.getY(), p.getZ()});
            b.put("s", NbtUtils.writeBlockState(e.getValue()));
            CompoundTag be = blockEntities.get(p);
            if (be != null) b.put("be", be);
            SimpleContainer c = containers.get(p);
            if (c != null) {
                b.putInt("size", c.getContainerSize());
                b.put("items", c.createTag(registries));
            }
            list.add(b);
        }
        tag.put("blocks", list);
        return tag;
    }

    public static CarStructure load(CompoundTag tag, HolderGetter<Block> blockLookup, HolderLookup.Provider registries) {
        CarStructure s = new CarStructure();
        for (Tag raw : tag.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) raw;
            int[] p = b.getIntArray("p");
            if (p.length != 3) continue;
            BlockPos pos = new BlockPos(p[0], p[1], p[2]);
            s.blocks.put(pos, NbtUtils.readBlockState(blockLookup, b.getCompound("s")));
            if (b.contains("be", Tag.TAG_COMPOUND)) s.blockEntities.put(pos, b.getCompound("be"));
            if (b.contains("items", Tag.TAG_LIST)) {
                SimpleContainer c = new SimpleContainer(Math.max(1, b.getInt("size")));
                c.fromTag(b.getList("items", Tag.TAG_COMPOUND), registries);
                s.containers.put(pos, c);
            }
        }
        s.analyse();
        return s;
    }

    /** What the client needs to draw the car: the blocks and their block entities' looks, not their contents. */
    public void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(blocks.size());
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            BlockPos p = e.getKey();
            buf.writeByte(p.getX());
            buf.writeByte(p.getY());
            buf.writeByte(p.getZ());
            buf.writeVarInt(Block.getId(e.getValue()));
            CompoundTag be = blockEntities.get(p);
            buf.writeBoolean(be != null);
            if (be != null) buf.writeNbt(be);
        }
    }

    public static CarStructure read(RegistryFriendlyByteBuf buf) {
        CarStructure s = new CarStructure();
        int n = buf.readVarInt();
        for (int i = 0; i < n; i++) {
            BlockPos p = new BlockPos(buf.readByte(), buf.readByte(), buf.readByte());
            s.blocks.put(p, Block.stateById(buf.readVarInt()));
            if (buf.readBoolean()) {
                CompoundTag be = buf.readNbt();
                if (be != null) s.blockEntities.put(p, be);
            }
        }
        s.analyse();
        return s;
    }
}
