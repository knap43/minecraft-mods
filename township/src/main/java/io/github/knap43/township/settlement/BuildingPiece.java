package io.github.knap43.township.settlement;

import io.github.knap43.township.Township;
import io.github.knap43.township.TownshipRegistry;
import io.github.knap43.township.blueprint.Blueprint;
import io.github.knap43.township.blueprint.Blueprints;
import io.github.knap43.township.crafting.Woods;
import io.github.knap43.township.town.SiteType;
import io.github.knap43.township.town.TownHallBlockEntity;
import io.github.knap43.township.town.WorkSite;
import io.github.knap43.township.worker.GuardGear;
import io.github.knap43.township.worker.Job;
import io.github.knap43.township.worker.WorkerData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One building of a generated settlement, raised from a blueprint. The ground is levelled under it
 * (a cobblestone footing beneath its floor, earth under its yard) and cleared above it, and the
 * people who live or keep watch there are settled in when it is built.
 */
public class BuildingPiece extends StructurePiece {
    /** Who lives at a building: a Township job, {@link #CIVILIAN}, {@link #GOLEM} or a farm animal. */
    public record Resident(String role, int site) {
    }

    /** A work site the settlement's hall starts out with. */
    public record Site(SiteType type, BlockPos min, BlockPos max, int id) {
    }

    public static final String CIVILIAN = "CIVILIAN", GOLEM = "GOLEM", SHEEP = "SHEEP", COW = "COW", PIG = "PIG";
    public static final ResourceKey<LootTable> STORES =
            ResourceKey.create(Registries.LOOT_TABLE, Township.id("chests/settlement_stores"));

    final String blueprintId;
    final BlockPos origin;
    final Rotation rotation;
    final String wood;
    final SettlementTier tier;
    @Nullable
    BlockPos hall;
    /** Fill the building's chests and barrels with the settlement's stores. */
    boolean stocked;
    final List<Resident> residents = new ArrayList<>();
    /** Set on the hall only: the settlement's name and its work sites. */
    String townName = "";
    final List<Site> sites = new ArrayList<>();

    BuildingPiece(Blueprint blueprint, BlockPos origin, Rotation rotation, String wood, SettlementTier tier) {
        super(SettlementRegistry.BUILDING.get(), 0, box(blueprint, origin, rotation));
        this.blueprintId = blueprint.id;
        this.origin = origin;
        this.rotation = rotation;
        this.wood = wood;
        this.tier = tier;
    }

    public BuildingPiece(CompoundTag tag) {
        super(SettlementRegistry.BUILDING.get(), tag);
        blueprintId = tag.getString("blueprint");
        origin = BlockPos.of(tag.getLong("origin"));
        Rotation rot;
        try {
            rot = Rotation.valueOf(tag.getString("rotation"));
        } catch (IllegalArgumentException e) {
            rot = Rotation.NONE;
        }
        rotation = rot;
        wood = Woods.ALL.contains(tag.getString("wood")) ? tag.getString("wood") : "oak";
        tier = SettlementTier.byIndex(tag.getInt("tier"));
        hall = tag.contains("hall") ? BlockPos.of(tag.getLong("hall")) : null;
        stocked = tag.getBoolean("stocked");
        for (Tag t : tag.getList("residents", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) t;
            residents.add(new Resident(r.getString("role"), r.getInt("site")));
        }
        townName = tag.getString("town");
        for (Tag t : tag.getList("sites", Tag.TAG_COMPOUND)) {
            CompoundTag s = (CompoundTag) t;
            try {
                sites.add(new Site(SiteType.valueOf(s.getString("type")), BlockPos.of(s.getLong("min")),
                        BlockPos.of(s.getLong("max")), s.getInt("id")));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    /** Where the first {@code block} of the design stands in the world, or the origin if it has none. */
    BlockPos blockOf(Block block) {
        Blueprint bp = Blueprints.get(blueprintId);
        List<BlockPos> found = bp == null ? List.of() : bp.find(block);
        return found.isEmpty() ? origin : bp.toWorld(origin, rotation, found.get(0));
    }

    static BoundingBox box(Blueprint blueprint, BlockPos origin, Rotation rotation) {
        BlockPos[] b = blueprint.bounds(origin, rotation);
        return BoundingBox.fromCorners(b[0], b[1]);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putString("blueprint", blueprintId);
        tag.putLong("origin", origin.asLong());
        tag.putString("rotation", rotation.name());
        tag.putString("wood", wood);
        tag.putInt("tier", tier.ordinal());
        if (hall != null) tag.putLong("hall", hall.asLong());
        tag.putBoolean("stocked", stocked);
        ListTag list = new ListTag();
        for (Resident r : residents) {
            CompoundTag t = new CompoundTag();
            t.putString("role", r.role());
            t.putInt("site", r.site());
            list.add(t);
        }
        tag.put("residents", list);
        if (!townName.isEmpty()) tag.putString("town", townName);
        ListTag siteList = new ListTag();
        for (Site s : sites) {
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
        Blueprint blueprint = Blueprints.get(blueprintId);
        if (blueprint == null) return;
        List<Blueprint.Placement> placements = blueprint.place(origin, rotation);
        Map<BlockPos, BlockState> design = new HashMap<>(placements.size() * 2);
        for (Blueprint.Placement p : placements) design.put(p.pos(), Woods.remap(p.state(), wood));

        BoundingBox box = getBoundingBox();
        int groundY = origin.getY();
        BlockState topsoil = level.getBiome(origin).is(Biomes.DESERT) ? Blocks.SAND.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = Math.max(box.minX(), chunkBox.minX()); x <= Math.min(box.maxX(), chunkBox.maxX()); x++) {
            for (int z = Math.max(box.minZ(), chunkBox.minZ()); z <= Math.min(box.maxZ(), chunkBox.maxZ()); z++) {
                BlockState floor = design.get(m.set(x, box.minY(), z));
                boolean footing = floor != null && !floor.isAir() && !(floor.getBlock() instanceof LiquidBlock);
                // Fill the ground up to the bottom layer: a footing under walls and floors, earth elsewhere.
                for (int y = box.minY() - 1; y > box.minY() - 24 && y > level.getMinBuildHeight(); y--) {
                    if (isGround(level.getBlockState(m.set(x, y, z)))) break;
                    level.setBlock(m, footing ? Blocks.COBBLESTONE.defaultBlockState() : Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                // Open parts of the bottom layer, such as a yard or a pen, become level ground.
                for (int y = box.minY(); y <= groundY; y++) {
                    if (design.containsKey(m.set(x, y, z)) || isGround(level.getBlockState(m))) continue;
                    level.setBlock(m, y == groundY ? topsoil : Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                // Clear the hillside, trees and water out of the building's way.
                for (int y = groundY + 1; y <= box.maxY() + 4; y++) {
                    if (design.containsKey(m.set(x, y, z)) || level.getBlockState(m).isAir()) continue;
                    level.setBlock(m, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }

        for (Blueprint.Placement p : placements) {
            BlockPos pos = p.pos();
            if (!chunkBox.isInside(pos)) continue;
            BlockState state = design.get(pos);
            if (state.getBlock() instanceof LiquidBlock) {
                level.setBlock(pos, state.getFluidState().createLegacyBlock(), Block.UPDATE_CLIENTS);
                level.scheduleTick(pos, state.getFluidState().getType(), 0);
                continue;
            }
            if (state.is(Blocks.FARMLAND)) state = state.setValue(FarmBlock.MOISTURE, FarmBlock.MAX_MOISTURE);
            level.setBlock(pos, state, Block.UPDATE_CLIENTS);
            if (state.isAir()) continue;
            // Fences, panes, stairs and the like join up with their neighbours once the chunk is finished.
            if (!state.isCollisionShapeFullBlock(level, pos)) level.getChunk(pos).markPosForPostprocessing(pos);
            if (state.is(Blocks.FARMLAND)) plant(level, random, pos.above(), design.get(pos.above()));
            if (stocked && level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity container) {
                container.setLootTable(STORES, random.nextLong());
            }
            if (!townName.isEmpty() && state.is(TownshipRegistry.TOWN_HALL.get())
                    && level.getBlockEntity(pos) instanceof TownHallBlockEntity town) {
                List<WorkSite> workSites = new ArrayList<>();
                for (Site s : sites) workSites.add(new WorkSite(s.id(), s.type(), s.min(), s.max()));
                town.foundSettlement(townName, tier.ordinal(), workSites);
            }
        }

        settle(level, random, blueprint, chunkBox);
    }

    private static boolean isGround(BlockState state) {
        return !state.canBeReplaced() && state.getFluidState().isEmpty() && !state.is(net.minecraft.tags.BlockTags.LEAVES)
                && !state.is(net.minecraft.tags.BlockTags.LOGS);
    }

    private static void plant(WorldGenLevel level, RandomSource random, BlockPos pos, @Nullable BlockState planned) {
        if (planned != null && !planned.isAir()) return;
        Block crop = switch (random.nextInt(4)) {
            case 0 -> Blocks.CARROTS;
            case 1 -> Blocks.POTATOES;
            default -> Blocks.WHEAT;
        };
        if (crop instanceof CropBlock c) level.setBlock(pos, c.getStateForAge(random.nextInt(c.getMaxAge() + 1)), Block.UPDATE_CLIENTS);
    }

    // ---- residents -------------------------------------------------------------------------

    /** Brings the building's people and animals to life, once, in the chunk where they stand. */
    private void settle(WorldGenLevel level, RandomSource random, Blueprint blueprint, BoundingBox chunkBox) {
        if (residents.isEmpty()) return;
        boolean penned = blueprintId.equals("animal_pen");
        BlockPos local = new BlockPos(blueprint.sizeX / 2, blueprint.groundLayers() + 1, penned ? blueprint.sizeZ / 2 : blueprint.sizeZ - 1);
        BlockPos column = blueprint.toWorld(origin, rotation, local);
        if (!chunkBox.isInside(column)) return;
        BlockPos spot = footing(level, column);
        ServerLevel server = level.getLevel();
        for (Resident r : residents) {
            Mob mob = switch (r.role()) {
                case GOLEM -> EntityType.IRON_GOLEM.create(server);
                case SHEEP -> EntityType.SHEEP.create(server);
                case COW -> EntityType.COW.create(server);
                case PIG -> EntityType.PIG.create(server);
                default -> EntityType.VILLAGER.create(server);
            };
            if (mob == null) continue;
            mob.moveTo(spot.getX() + 0.3 + random.nextDouble() * 0.4, spot.getY(), spot.getZ() + 0.3 + random.nextDouble() * 0.4,
                    random.nextFloat() * 360.0F, 0.0F);
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), MobSpawnType.STRUCTURE, null);
            mob.setPersistenceRequired();
            if (mob instanceof IronGolem golem) golem.setPlayerCreated(false);
            if (mob instanceof Villager villager) {
                villager.setVillagerData(villager.getVillagerData().setType(VillagerType.byBiome(level.getBiome(spot))));
                Job job = jobOf(r.role());
                if (job != null && hall != null) {
                    WorkerData data = new WorkerData();
                    data.hall = hall;
                    data.job = job;
                    data.site = r.site();
                    villager.setData(TownshipRegistry.WORKER, data);
                    if (job == Job.GUARD) GuardGear.outfit(villager, tier.ordinal());
                }
            }
            level.addFreshEntityWithPassengers(mob);
        }
    }

    @Nullable
    private static Job jobOf(String role) {
        try {
            return Job.valueOf(role);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The first place in {@code column}, from the building's floor up, with room to stand. */
    private BlockPos footing(WorldGenLevel level, BlockPos column) {
        BlockPos.MutableBlockPos m = column.mutable();
        for (int i = 0; i < 16; i++, m.move(Direction.UP)) {
            if (level.getBlockState(m).getCollisionShape(level, m).isEmpty()
                    && level.getBlockState(m.above()).getCollisionShape(level, m.above()).isEmpty()
                    && level.getFluidState(m).isEmpty()) {
                return m.immutable();
            }
        }
        return column;
    }
}
