package io.github.knap43.township.settlement;

import io.github.knap43.township.crafting.Woods;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * A stretch of street or palisade that follows the lie of the land, column by column, rather than
 * standing on one level the way a building does. Streets cross water on planks.
 */
public class GroundPiece extends StructurePiece {
    public enum Kind { DIRT_ROAD, STONE_ROAD, PALISADE }

    final Kind kind;
    final String wood;

    GroundPiece(Kind kind, String wood, BoundingBox box) {
        super(SettlementRegistry.GROUND.get(), 0, box);
        this.kind = kind;
        this.wood = wood;
    }

    public GroundPiece(CompoundTag tag) {
        super(SettlementRegistry.GROUND.get(), tag);
        Kind k;
        try {
            k = Kind.valueOf(tag.getString("kind"));
        } catch (IllegalArgumentException e) {
            k = Kind.DIRT_ROAD;
        }
        kind = k;
        wood = Woods.ALL.contains(tag.getString("wood")) ? tag.getString("wood") : "oak";
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putString("kind", kind.name());
        tag.putString("wood", wood);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                            BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        BoundingBox box = getBoundingBox();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = Math.max(box.minX(), chunkBox.minX()); x <= Math.min(box.maxX(), chunkBox.maxX()); x++) {
            for (int z = Math.max(box.minZ(), chunkBox.minZ()); z <= Math.min(box.maxZ(), chunkBox.maxZ()); z++) {
                m.set(x, level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1, z);
                BlockState s = level.getBlockState(m);
                // Grass, flowers and snow give way.
                for (int i = 0; i < 4 && !s.isAir() && s.getFluidState().isEmpty() && isLoose(s); i++) {
                    level.setBlock(m, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    s = level.getBlockState(m.move(Direction.DOWN));
                }
                boolean water = s.getFluidState().is(FluidTags.WATER) || s.is(Blocks.ICE);
                if (kind == Kind.PALISADE) {
                    if (water || !isNatural(s)) continue;
                    BlockState log = Woods.remap(Blocks.OAK_LOG.defaultBlockState(), wood);
                    for (int i = 1; i <= 3; i++) level.setBlock(m.move(Direction.UP), log, Block.UPDATE_CLIENTS);
                } else if (water) {
                    level.setBlock(m, Woods.remap(Blocks.OAK_PLANKS.defaultBlockState(), wood), Block.UPDATE_CLIENTS);
                } else if (isNatural(s)) {
                    level.setBlock(m, surface(random), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    private BlockState surface(RandomSource random) {
        if (kind == Kind.DIRT_ROAD) return Blocks.DIRT_PATH.defaultBlockState();
        int r = random.nextInt(20);
        if (r < 8) return Blocks.COBBLESTONE.defaultBlockState();
        if (r < 14) return Blocks.STONE_BRICKS.defaultBlockState();
        if (r < 17) return Blocks.ANDESITE.defaultBlockState();
        return Blocks.MOSSY_COBBLESTONE.defaultBlockState();
    }

    private static boolean isLoose(BlockState s) {
        return s.canBeReplaced() || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || s.is(BlockTags.REPLACEABLE_BY_TREES)
                || s.is(Blocks.SNOW);
    }

    /** Untouched ground: the streets keep off floors, footings and anything else already built. */
    private static boolean isNatural(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(Blocks.GRAVEL) || s.is(BlockTags.BASE_STONE_OVERWORLD)
                || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.CLAY) || s.is(BlockTags.TERRACOTTA) || s.is(Blocks.SANDSTONE)
                || s.is(Blocks.DIRT_PATH);
    }
}
