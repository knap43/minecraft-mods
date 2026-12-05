package io.github.knap43.township.blueprint;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A structure in the catalogue. Local coordinates run x west→east, y up, z north→south, and the
 * front of every blueprint faces south. Layer 0 replaces the ground the player clicks on.
 */
public final class Blueprint {
    /** One block of a placed blueprint. {@code state} is air where the blueprint demands a clear space. */
    public record Placement(BlockPos pos, BlockState state, boolean late, boolean companion) {
    }

    record Entry(BlockPos local, BlockState state) {
    }

    public final String id;
    public final String name;
    public final String description;
    /** The heading the catalogue files it under, such as "Plains"; empty for Township's own. */
    public String group = "";
    public final int sizeX, sizeY, sizeZ;
    /** How many layers lie below the clicked ground, e.g. a bridge's piers. */
    final int ground;
    /** Anchored at its front edge, reaching away from the player, rather than centred on the click. */
    final boolean frontAnchored;
    final List<Entry> entries;
    private Map<Item, Integer> materials;

    Blueprint(String id, String name, String description, int sizeX, int sizeY, int sizeZ, int ground,
              boolean frontAnchored, List<Entry> entries) {
        this.ground = ground;
        this.frontAnchored = frontAnchored;
        this.id = id;
        this.name = name;
        this.description = description;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.entries = entries;
    }

    /** Rotation that turns the blueprint's front towards a player looking in {@code facing}. */
    public static Rotation rotationFor(Direction facing) {
        return switch (facing) {
            case EAST -> Rotation.CLOCKWISE_90;
            case SOUTH -> Rotation.CLOCKWISE_180;
            case WEST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    /** The block the blueprint's ground layer replaces, given the block and face clicked. */
    public static BlockPos originFor(BlockPos clicked, Direction face) {
        return face == Direction.UP ? clicked : clicked.relative(face);
    }

    public BlockPos toWorld(BlockPos origin, Rotation rotation, BlockPos local) {
        int anchorZ = frontAnchored ? sizeZ - 1 : sizeZ / 2;
        return origin.offset(local.offset(-sizeX / 2, -ground, -anchorZ).rotate(rotation));
    }

    /** Every block of the blueprint in build order: solid blocks bottom-up, then fittings. */
    public List<Placement> place(BlockPos origin, Rotation rotation) {
        List<Placement> out = new ArrayList<>(entries.size());
        for (Entry e : entries) {
            BlockState state = e.state.rotate(rotation);
            out.add(new Placement(toWorld(origin, rotation, e.local), state, isLate(state), isCompanion(state)));
        }
        out.sort(Comparator.comparing(Placement::late).thenComparingInt(p -> p.pos().getY()));
        return out;
    }

    /** How many layers lie below the clicked ground. */
    public int groundLayers() {
        return ground;
    }

    /** Local positions of every block of {@code block} in the design. */
    public List<BlockPos> find(Block block) {
        List<BlockPos> out = new ArrayList<>();
        for (Entry e : entries) if (e.state.is(block)) out.add(e.local);
        return out;
    }

    /** How many beds the design has. */
    public int beds() {
        int n = 0;
        for (Entry e : entries) {
            if (e.state.getBlock() instanceof BedBlock && e.state.getValue(BlockStateProperties.BED_PART) == BedPart.FOOT) n++;
        }
        return n;
    }

    /** Footprint corners (inclusive) of the blueprint placed at {@code origin}. */
    public BlockPos[] bounds(BlockPos origin, Rotation rotation) {
        BlockPos a = toWorld(origin, rotation, BlockPos.ZERO);
        BlockPos b = toWorld(origin, rotation, new BlockPos(sizeX - 1, sizeY - 1, sizeZ - 1));
        return new BlockPos[]{
                new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ())),
                new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()))
        };
    }

    /** Total materials, most needed first. */
    public Map<Item, Integer> materials() {
        if (materials == null) {
            Map<Item, Integer> m = new LinkedHashMap<>();
            for (Entry e : entries) {
                Item item = costOf(e.state);
                if (item != Items.AIR && !isCompanion(e.state)) m.merge(item, 1, Integer::sum);
            }
            List<Map.Entry<Item, Integer>> sorted = new ArrayList<>(m.entrySet());
            sorted.sort(Map.Entry.<Item, Integer>comparingByValue().reversed());
            materials = new LinkedHashMap<>();
            for (Map.Entry<Item, Integer> en : sorted) materials.put(en.getKey(), en.getValue());
        }
        return materials;
    }

    /** The item a builder spends to place {@code state}, or air if it costs nothing. */
    public static Item costOf(BlockState state) {
        if (state.isAir()) return Items.AIR;
        Block block = state.getBlock();
        if (block instanceof LiquidBlock) {
            return state.getFluidState().is(Fluids.WATER) ? Items.WATER_BUCKET
                    : state.getFluidState().is(Fluids.LAVA) ? Items.LAVA_BUCKET : Items.AIR;
        }
        if (block == Blocks.FARMLAND || block == Blocks.DIRT_PATH || block == Blocks.GRASS_BLOCK
                || block == Blocks.PODZOL || block == Blocks.MYCELIUM) return Items.DIRT;
        return block.asItem();
    }

    /** The upper half of a door or the head of a bed, placed together with its other half. */
    public static boolean isCompanion(BlockState state) {
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) return true;
        return state.hasProperty(BlockStateProperties.BED_PART) && state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD;
    }

    /** Fittings that hang on or stand upon other blocks go in last. */
    static boolean isLate(BlockState state) {
        Block b = state.getBlock();
        if (state.isAir() || b instanceof LiquidBlock) return false;
        return b instanceof DoorBlock || b instanceof BedBlock || b instanceof CarpetBlock || b instanceof LanternBlock
                || b instanceof LadderBlock || b instanceof TrapDoorBlock
                || state.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty()).isEmpty();
    }
}
