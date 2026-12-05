package io.github.knap43.township.settlement;

import io.github.knap43.township.TownshipRegistry;
import io.github.knap43.township.town.TownHallBlockEntity;
import io.github.knap43.township.town.WorkSite;
import io.github.knap43.township.worker.GuardGear;
import io.github.knap43.township.worker.Job;
import io.github.knap43.township.worker.WorkerData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.level.WorldGenLevel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Settles a generated settlement's people and animals, and sets up its hall. */
final class Residents {
    private Residents() {
    }

    /** Gives the hall at {@code pos} its name, size and work sites. */
    static void foundHall(WorldGenLevel level, BlockPos pos, String name, SettlementTier tier, List<BuildingPiece.Site> sites) {
        if (!(level.getBlockEntity(pos) instanceof TownHallBlockEntity town)) return;
        List<WorkSite> workSites = new ArrayList<>();
        for (BuildingPiece.Site s : sites) workSites.add(new WorkSite(s.id(), s.type(), s.min(), s.max()));
        town.foundSettlement(name, tier.ordinal(), workSites);
    }

    /** Spawns {@code residents} at the first place in {@code column} with room to stand. */
    static void spawn(WorldGenLevel level, RandomSource random, BlockPos column, List<BuildingPiece.Resident> residents,
                      @Nullable BlockPos hall, SettlementTier tier) {
        BlockPos spot = footing(level, column);
        ServerLevel server = level.getLevel();
        for (BuildingPiece.Resident r : residents) {
            Mob mob = switch (r.role()) {
                case BuildingPiece.GOLEM -> EntityType.IRON_GOLEM.create(server);
                case BuildingPiece.SHEEP -> EntityType.SHEEP.create(server);
                case BuildingPiece.COW -> EntityType.COW.create(server);
                case BuildingPiece.PIG -> EntityType.PIG.create(server);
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

    /** The first place in {@code column}, from the given height up, with room to stand. */
    private static BlockPos footing(WorldGenLevel level, BlockPos column) {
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
