package io.github.knap43.township.settlement;

import io.github.knap43.township.TownshipRegistry;
import io.github.knap43.township.town.SiteType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Township's touches on a settlement laid out by another mod: a few blocks, such as the town hall
 * and its chests set into the village square, and the people and animals who belong at a spot.
 */
public class MarkerPiece extends StructurePiece {
    /** Where the residents appear. */
    final BlockPos anchor;
    final Map<BlockPos, BlockState> blocks;
    final SettlementTier tier;
    @Nullable
    BlockPos hall;
    boolean stocked;
    final List<BuildingPiece.Resident> residents = new ArrayList<>();
    String townName = "";
    final List<BuildingPiece.Site> sites = new ArrayList<>();

    MarkerPiece(BlockPos anchor, Map<BlockPos, BlockState> blocks, SettlementTier tier) {
        super(SettlementRegistry.MARKER.get(), 0, box(anchor, blocks));
        this.anchor = anchor;
        this.blocks = blocks;
        this.tier = tier;
    }

    public MarkerPiece(CompoundTag tag) {
        super(SettlementRegistry.MARKER.get(), tag);
        anchor = BlockPos.of(tag.getLong("anchor"));
        blocks = new LinkedHashMap<>();
        for (Tag t : tag.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            blocks.put(BlockPos.of(b.getLong("pos")), NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), b.getCompound("state")));
        }
        tier = SettlementTier.byIndex(tag.getInt("tier"));
        hall = tag.contains("hall") ? BlockPos.of(tag.getLong("hall")) : null;
        stocked = tag.getBoolean("stocked");
        for (Tag t : tag.getList("residents", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) t;
            residents.add(new BuildingPiece.Resident(r.getString("role"), r.getInt("site")));
        }
        townName = tag.getString("town");
        for (Tag t : tag.getList("sites", Tag.TAG_COMPOUND)) {
            CompoundTag s = (CompoundTag) t;
            try {
                sites.add(new BuildingPiece.Site(SiteType.valueOf(s.getString("type")), BlockPos.of(s.getLong("min")),
                        BlockPos.of(s.getLong("max")), s.getInt("id")));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private static BoundingBox box(BlockPos anchor, Map<BlockPos, BlockState> blocks) {
        List<BlockPos> all = new ArrayList<>(blocks.keySet());
        all.add(anchor);
        return BoundingBox.encapsulatingPositions(all).orElse(new BoundingBox(anchor));
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putLong("anchor", anchor.asLong());
        ListTag list = new ListTag();
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            CompoundTag b = new CompoundTag();
            b.putLong("pos", e.getKey().asLong());
            b.put("state", NbtUtils.writeBlockState(e.getValue()));
            list.add(b);
        }
        tag.put("blocks", list);
        tag.putInt("tier", tier.ordinal());
        if (hall != null) tag.putLong("hall", hall.asLong());
        tag.putBoolean("stocked", stocked);
        ListTag res = new ListTag();
        for (BuildingPiece.Resident r : residents) {
            CompoundTag t = new CompoundTag();
            t.putString("role", r.role());
            t.putInt("site", r.site());
            res.add(t);
        }
        tag.put("residents", res);
        if (!townName.isEmpty()) tag.putString("town", townName);
        ListTag siteList = new ListTag();
        for (BuildingPiece.Site s : sites) {
            CompoundTag t = new CompoundTag();
            t.putString("type", s.type().name());
            t.putLong("min", s.min().asLong());
            t.putLong("max", s.max().asLong());
            t.putInt("id", s.id());
            siteList.add(t);
        }
        tag.put("sites", siteList);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                            BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            BlockPos pos = e.getKey();
            if (!chunkBox.isInside(pos)) continue;
            BlockState state = e.getValue();
            level.setBlock(pos, state, Block.UPDATE_CLIENTS);
            if (stocked && level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity container) {
                container.setLootTable(BuildingPiece.STORES, random.nextLong());
            }
            if (!townName.isEmpty() && state.is(TownshipRegistry.TOWN_HALL.get())) Residents.foundHall(level, pos, townName, tier, sites);
        }
        if (!residents.isEmpty() && chunkBox.isInside(anchor)) Residents.spawn(level, random, anchor, residents, hall, tier);
    }
}
