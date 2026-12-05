package io.github.knap43.township.settlement;

import io.github.knap43.township.mixin.SinglePoolElementAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

/**
 * Reads the buildings another mod's jigsaw village is made of: where its fields lie, and where in
 * its village square there is room to set down a town hall and its chests.
 */
final class EpicTemplates {
    /** Where the hall goes in the square, the chests beside it, and where its people first stand. */
    record Square(BlockPos hall, List<BlockPos> chests, BlockPos stand, Direction facing) {
    }

    /** Each square's spot for the hall, in the template's own coordinates, worked out once. */
    private static final Map<StructureTemplate, Optional<BlockPos>> SPOTS = Collections.synchronizedMap(new WeakHashMap<>());

    private EpicTemplates() {
    }

    @Nullable
    static StructureTemplate template(StructureTemplateManager manager, PoolElementStructurePiece piece) {
        if (!(piece.getElement() instanceof SinglePoolElement element)) return null;
        return ((SinglePoolElementAccessor) element).township$template().map(manager::getOrCreate, t -> t);
    }

    @Nullable
    static ResourceLocation location(PoolElementStructurePiece piece) {
        if (!(piece.getElement() instanceof SinglePoolElement element)) return null;
        return ((SinglePoolElementAccessor) element).township$template().map(l -> l, t -> null);
    }

    private static StructurePlaceSettings settings(PoolElementStructurePiece piece) {
        return new StructurePlaceSettings().setRotation(piece.getRotation());
    }

    private static BlockPos toWorld(PoolElementStructurePiece piece, BlockPos local) {
        return piece.getPosition().offset(StructureTemplate.calculateRelativePosition(settings(piece), local));
    }

    /** The farmland of a piece, in world coordinates (heights as designed, before following the ground). */
    static List<BlockPos> farmland(StructureTemplateManager manager, PoolElementStructurePiece piece) {
        StructureTemplate t = template(manager, piece);
        if (t == null) return List.of();
        List<BlockPos> out = new ArrayList<>();
        for (StructureTemplate.StructureBlockInfo info : t.filterBlocks(piece.getPosition(), settings(piece), Blocks.FARMLAND)) out.add(info.pos());
        return out;
    }

    @Nullable
    static Square square(StructureTemplateManager manager, PoolElementStructurePiece piece) {
        StructureTemplate t = template(manager, piece);
        if (t == null) return null;
        Optional<BlockPos> local = SPOTS.computeIfAbsent(t, EpicTemplates::findSpot);
        if (local.isEmpty()) return null;
        BlockPos h = local.get();
        return new Square(toWorld(piece, h), List.of(toWorld(piece, h.east()), toWorld(piece, h.west())),
                toWorld(piece, h.south()), piece.getRotation().rotate(Direction.SOUTH));
    }

    /**
     * The open floor nearest the middle of the square, low down, with room either side for a chest
     * and in front for someone to stand, and clear of the places streets join on.
     */
    private static Optional<BlockPos> findSpot(StructureTemplate template) {
        CompoundTag tag = template.save(new CompoundTag());
        if (!tag.contains("palette", Tag.TAG_LIST)) return Optional.empty();
        ListTag palette = tag.getList("palette", Tag.TAG_COMPOUND);
        BlockState[] states = new BlockState[palette.size()];
        for (int i = 0; i < states.length; i++) states[i] = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), palette.getCompound(i));
        Map<BlockPos, BlockState> grid = new HashMap<>();
        List<BlockPos> joins = new ArrayList<>();
        for (Tag t : tag.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            ListTag p = b.getList("pos", Tag.TAG_INT);
            int index = b.getInt("state");
            if (index < 0 || index >= states.length) continue;
            BlockPos pos = new BlockPos(p.getInt(0), p.getInt(1), p.getInt(2));
            grid.put(pos, states[index]);
            if (states[index].is(Blocks.JIGSAW)) joins.add(pos);
        }
        Vec3i size = template.getSize();
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (BlockPos p : grid.keySet()) {
            if (p.getY() < 1 || p.getY() > 6) continue;
            if (!open(grid, p) || !open(grid, p.east()) || !open(grid, p.west()) || !open(grid, p.south())) continue;
            boolean nearJoin = false;
            for (BlockPos j : joins) nearJoin |= j.distManhattan(p) <= 3;
            if (nearJoin) continue;
            double dx = p.getX() - size.getX() / 2.0, dz = p.getZ() - size.getZ() / 2.0;
            double score = dx * dx + dz * dz + 32.0 * (p.getY() - 1) * (p.getY() - 1);
            if (score < bestScore) {
                best = p;
                bestScore = score;
            }
        }
        return Optional.ofNullable(best);
    }

    /** Air with air above and a solid floor below. */
    private static boolean open(Map<BlockPos, BlockState> grid, BlockPos p) {
        BlockState at = grid.get(p), up = grid.get(p.above()), floor = grid.get(p.below());
        return at != null && at.isAir() && up != null && up.isAir() && floor != null && !floor.is(Blocks.FARMLAND)
                && floor.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }
}
