package io.github.knap43.township.railway;

import io.github.knap43.township.Township;
import io.github.knap43.township.town.TownHallBlockEntity;
import io.github.knap43.township.town.TownIndex;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.neoforged.neoforge.common.Tags;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.fml.ModList;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Railways between towns, laid by a town's builders with Iron Horse's track. */
public final class Railways {
    public static final String IRON_HORSE = "ironhorse";
    /** Farthest apart two towns may be for a railway between them. */
    public static final int MAX_DISTANCE = 2048;

    private Railways() {
    }

    public static boolean available() {
        return ModList.get().isLoaded(IRON_HORSE);
    }

    public static Item trackItem() {
        return IronHorseLink.trackItem();
    }

    public static Item stationItem() {
        return IronHorseLink.stationItem();
    }

    /** Keeps the chunks around {@code pos} loaded and ticking for the next quarter of a minute. */
    public static void keepLoaded(ServerLevel level, BlockPos pos) {
        io.github.knap43.township.town.Tickets.keepLoaded(level, pos);
    }

    /**
     * Land as nature made it, which a railway may cut through: earth, rock, sand, snow and ice,
     * trees and plants. Anything else was built by someone, and the builders leave it be.
     */
    public static boolean natural(BlockState s) {
        if (s.isAir() || !s.getFluidState().isEmpty() || s.canBeReplaced()) return true;
        if (s.is(BlockTags.OVERWORLD_CARVER_REPLACEABLES) || s.is(BlockTags.DIRT) || s.is(BlockTags.SAND)
                || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BASE_STONE_NETHER) || s.is(BlockTags.LOGS)
                || s.is(BlockTags.LEAVES) || s.is(BlockTags.SNOW) || s.is(BlockTags.ICE) || s.is(BlockTags.TERRACOTTA)
                || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || s.is(BlockTags.CORAL_BLOCKS) || s.is(BlockTags.CORALS)
                || s.is(BlockTags.NYLIUM) || s.is(BlockTags.WART_BLOCKS) || s.is(BlockTags.CAVE_VINES)
                || s.is(Tags.Blocks.ORES)) return true;
        return s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.CACTUS) || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.BAMBOO)
                || s.is(Blocks.PUMPKIN) || s.is(Blocks.MELON) || s.is(Blocks.BROWN_MUSHROOM_BLOCK) || s.is(Blocks.RED_MUSHROOM_BLOCK)
                || s.is(Blocks.MUSHROOM_STEM) || s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.VINE) || s.is(Blocks.POINTED_DRIPSTONE)
                || s.is(Blocks.MANGROVE_ROOTS) || s.is(Blocks.MUDDY_MANGROVE_ROOTS) || s.is(Blocks.SWEET_BERRY_BUSH)
                || s.is(Blocks.COCOA) || s.is(Blocks.BIG_DRIPLEAF) || s.is(Blocks.BIG_DRIPLEAF_STEM) || s.is(Blocks.KELP)
                || s.is(Blocks.KELP_PLANT) || s.is(Blocks.OBSIDIAN) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.SOUL_SAND)
                || s.is(Blocks.CALCITE) || s.is(Blocks.SMOOTH_BASALT) || s.is(Blocks.AMETHYST_BLOCK) || s.is(Blocks.BUDDING_AMETHYST)
                || s.is(Blocks.AMETHYST_CLUSTER) || s.is(Blocks.DRIPSTONE_BLOCK);
    }

    /** How far out a town reaches, as far as a railway must keep clear of it. */
    static double reach(TownIndex.Entry town) {
        return switch (town.tier()) {
            case 0 -> 40;
            case 1 -> 56;
            case 2 -> 72;
            case 3 -> 96;
            default -> 48;
        };
    }

    /**
     * Surveys a railway from {@code hall}'s town to {@code dest}'s, away from the server thread, and
     * orders it built once a route is found. The player hears how it went.
     */
    public static void survey(ServerPlayer player, ServerLevel level, TownHallBlockEntity hall, TownIndex.Entry dest) {
        BlockPos from = hall.getBlockPos().immutable();
        String destName = dest.name().isEmpty() ? dest.ownerName() : dest.name();
        double dx = dest.hall().getX() - from.getX(), dz = dest.hall().getZ() - from.getZ();
        double dist = Math.hypot(dx, dz);
        TownIndex.Entry self = null;
        List<RoutePlanner.Zone> avoid = new ArrayList<>();
        for (TownIndex.Entry e : TownIndex.get(level.getServer()).entries()) {
            if (!e.dimension().equals(level.dimension().location())) continue;
            if (e.hall().equals(from)) self = e;
            avoid.add(new RoutePlanner.Zone(e.hall().getX() + 0.5, e.hall().getZ() + 0.5, reach(e)));
        }
        double outA = self == null ? 48 : reach(self) + 8, outB = reach(dest) + 8;
        if (dist < outA + outB + RoutePlanner.PIECE) {
            player.sendSystemMessage(Component.translatable("message.township.railway_too_near", destName));
            return;
        }
        // The line leaves each town at its edge, on the side facing the other.
        double ux = dx / dist, uz = dz / dist;
        int sx = (int) Math.floor(from.getX() + 0.5 + ux * outA), sz = (int) Math.floor(from.getZ() + 0.5 + uz * outA);
        int ex = (int) Math.floor(dest.hall().getX() + 0.5 - ux * outB), ez = (int) Math.floor(dest.hall().getZ() + 0.5 - uz * outB);
        int startBed = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, sx, sz);
        int endBed = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ex, ez);
        player.sendSystemMessage(Component.translatable("message.township.railway_surveying", destName));
        RoutePlanner planner = new RoutePlanner(level);
        CompletableFuture.supplyAsync(() -> planner.plan(sx + 0.5, sz + 0.5, startBed, ex + 0.5, ez + 0.5, endBed, avoid), Util.backgroundExecutor())
                .whenCompleteAsync((result, error) -> {
                    if (error != null) {
                        Township.LOG.error("Railway survey failed", error);
                        player.sendSystemMessage(Component.translatable("message.township.railway_no_route", destName));
                        return;
                    }
                    Township.LOG.info("Surveyed a railway from {} to {}: {}", from.toShortString(), destName,
                            result.waypoints() == null ? result.problem() : result.waypoints().size() - 1 + " stretches");
                    if (result.waypoints() == null) {
                        player.sendSystemMessage(Component.translatable("message.township.railway_" + result.problem(), destName));
                        return;
                    }
                    if (!(level.getBlockEntity(from) instanceof TownHallBlockEntity h)) return;
                    RailwayOrder order = new RailwayOrder(h.newOrderId(), from, dest.hall(), destName, result.waypoints());
                    h.addOrder(order);
                    player.sendSystemMessage(Component.translatable("message.township.railway_planned", destName,
                            (int) Math.round(order.totalLength()), order.totalTrack()));
                }, level.getServer());
    }
}
