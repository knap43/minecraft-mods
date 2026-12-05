package io.github.knap43.township.town;

import io.github.knap43.township.Township;
import io.github.knap43.township.TownshipRegistry;
import io.github.knap43.township.appearance.Names;
import io.github.knap43.township.blueprint.Blueprint;
import io.github.knap43.township.blueprint.Blueprints;
import io.github.knap43.township.crafting.Crafting;
import io.github.knap43.township.network.TownSnapshot;
import io.github.knap43.township.network.TownshipNetwork.TownAction;
import io.github.knap43.township.worker.Job;
import io.github.knap43.township.worker.WorkerAI;
import io.github.knap43.township.worker.WorkerData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Server side of the town hall screen. */
public final class TownActions {
    /** Actions 7 and 8 handed out the retired survey rod and construction plans. */
    public static final int REFRESH = 0, HIRE = 1, DISMISS = 2, SET_JOB = 3, SET_SITE = 4, CREATE_SITE = 5,
            DELETE_SITE = 6, CANCEL_ORDER = 9, PLACE_ORDER = 10,
            RENAME = 11, PLAN_RAILWAY = 12;

    /** Positions travel as text in a {@link TownAction}: "x y z" groups separated by spaces. */
    public static String encode(BlockPos... positions) {
        StringBuilder sb = new StringBuilder();
        for (BlockPos p : positions) {
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(p.getX()).append(' ').append(p.getY()).append(' ').append(p.getZ());
        }
        return sb.toString();
    }

    @Nullable
    private static BlockPos[] decode(String text, int count) {
        String[] parts = text.trim().split(" ");
        if (parts.length != count * 3) return null;
        BlockPos[] out = new BlockPos[count];
        try {
            for (int i = 0; i < count; i++) {
                out[i] = new BlockPos(Integer.parseInt(parts[i * 3]), Integer.parseInt(parts[i * 3 + 1]), Integer.parseInt(parts[i * 3 + 2]));
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return out;
    }

    /** How far from the hall villagers can be hired. */
    public static final int HIRE_RADIUS = 32;
    public static final int MAX_SITE_SPAN = 64;

    private TownActions() {
    }

    private static boolean mayManage(ServerPlayer player, TownHallBlockEntity hall) {
        if (hall.owner() == null) {
            // A free settlement is not claimed by walking in: operators may look after it, nobody owns it.
            if (hall.isSettlement()) return player.hasPermissions(2);
            hall.setOwner(player.getUUID(), player.getGameProfile().getName());
            return true;
        }
        return hall.owner().equals(player.getUUID()) || player.hasPermissions(2);
    }

    public static void open(ServerPlayer player, TownHallBlockEntity hall) {
        // Operators look after other people's towns while sneaking; otherwise they conquer like anyone.
        boolean own = hall.owner() != null && hall.owner().equals(player.getUUID());
        boolean steward = player.hasPermissions(2) && player.isShiftKeyDown();
        if (!own && !steward && (hall.owner() != null || hall.isSettlement())) {
            if (!conquer(player, hall)) return;
        } else if (!mayManage(player, hall)) {
            return;
        }
        PacketDistributor.sendToPlayer(player, snapshot(player.serverLevel(), hall));
    }

    /**
     * A town is taken by whoever reaches its hall once none of its guards and golems are left
     * standing. Returns whether {@code player} took it.
     */
    private static boolean conquer(ServerPlayer player, TownHallBlockEntity hall) {
        ServerLevel level = player.serverLevel();
        Component name = hall.townName();
        int defenders = defenders(level, hall);
        if (defenders > 0) {
            player.displayClientMessage(Component.translatable("message.township.defended", name, defenders), true);
            return false;
        }
        UUID previous = hall.owner();
        hall.conquer(player);
        player.server.getPlayerList().broadcastSystemMessage(
                Component.translatable("message.township.conquered", player.getDisplayName(), name), false);
        if (previous != null && player.server.getPlayerList().getPlayer(previous) instanceof ServerPlayer loser) {
            loser.sendSystemMessage(Component.translatable("message.township.lost", name, player.getDisplayName()));
        }
        return true;
    }

    /** The town's guards, wherever they are in town, and every iron golem within its bounds. */
    public static int defenders(ServerLevel level, TownHallBlockEntity hall) {
        BlockPos pos = hall.getBlockPos();
        int r = Township.TOWN_RADIUS;
        AABB box = new AABB(pos).inflate(r, 64, r);
        int guards = level.getEntitiesOfClass(Villager.class, box, v -> v.isAlive() && v.hasData(TownshipRegistry.WORKER)
                && pos.equals(v.getData(TownshipRegistry.WORKER).hall) && (v.getData(TownshipRegistry.WORKER).job == Job.GUARD || (v.getData(TownshipRegistry.WORKER).job == Job.SOLDIER
                        && v.getData(TownshipRegistry.WORKER).order == io.github.knap43.township.worker.SoldierOrder.GARRISON))).size();
        int golems = level.getEntitiesOfClass(net.minecraft.world.entity.animal.IronGolem.class, box,
                g -> g.isAlive() && hall.inTown(g.blockPosition())).size();
        return guards + golems;
    }

    public static void handle(ServerPlayer player, TownAction a) {
        ServerLevel level = player.serverLevel();
        if (!level.isLoaded(a.hall()) || player.distanceToSqr(a.hall().getCenter()) > 48 * 48) return;
        if (!(level.getBlockEntity(a.hall()) instanceof TownHallBlockEntity hall) || !mayManage(player, hall)) return;

        switch (a.action()) {
            case HIRE -> {
                Villager v = villager(level, a);
                if (v != null && !v.isBaby() && v.distanceToSqr(a.hall().getCenter()) <= HIRE_RADIUS * HIRE_RADIUS
                        && (!v.hasData(TownshipRegistry.WORKER) || !v.getData(TownshipRegistry.WORKER).hired())) {
                    WorkerData d = v.getData(TownshipRegistry.WORKER);
                    d.hall = hall.getBlockPos();
                    d.job = Job.NONE;
                    d.site = -1;
                    v.setData(TownshipRegistry.WORKER, d);
                }
            }
            case DISMISS -> {
                Villager v = worker(level, a, hall);
                if (v != null) WorkerAI.dismiss(v, v.getData(TownshipRegistry.WORKER), level);
            }
            case SET_JOB -> {
                Villager v = worker(level, a, hall);
                if (v != null) {
                    WorkerData d = v.getData(TownshipRegistry.WORKER);
                    d.job = Job.byIndex(a.arg());
                    d.order = io.github.knap43.township.worker.SoldierOrder.GARRISON;
                    d.leader = null;
                    d.site = leastBusySite(level, hall, d.job);
                }
            }
            case SET_SITE -> {
                Villager v = worker(level, a, hall);
                if (v != null) {
                    WorkerData d = v.getData(TownshipRegistry.WORKER);
                    WorkSite s = hall.site(a.arg());
                    d.site = s != null && s.type == d.job.site ? s.id : -1;
                }
            }
            case CREATE_SITE -> createSite(player, hall, SiteType.byIndex(a.arg()), decode(a.text(), 2));
            case DELETE_SITE -> hall.removeSite(a.arg());
            case PLACE_ORDER -> placeOrder(player, hall, a);
            case CANCEL_ORDER -> hall.removeOrder(a.arg());
            case RENAME -> hall.rename(a.text());
            case PLAN_RAILWAY -> planRailway(player, level, hall, a.text());
            default -> {
            }
        }
        PacketDistributor.sendToPlayer(player, snapshot(level, hall));
    }

    /** Text: the blueprint id, then the origin, then the rotation's index, separated by spaces. */
    /** Surveys a railway to the town whose hall stands at {@code text} ("x y z"), and orders it built. */
    private static void planRailway(ServerPlayer player, ServerLevel level, TownHallBlockEntity hall, String text) {
        if (!io.github.knap43.township.railway.Railways.available()) return;
        BlockPos[] at = decode(text, 1);
        if (at == null) return;
        BlockPos dest = at[0];
        TownIndex.Entry town = null;
        for (TownIndex.Entry e : TownIndex.get(level.getServer()).entries()) {
            if (e.dimension().equals(level.dimension().location()) && e.hall().equals(dest)) town = e;
        }
        if (town == null || dest.equals(hall.getBlockPos())) return;
        String name = town.name().isEmpty() ? town.ownerName() : town.name();
        if (Math.sqrt(dest.distSqr(hall.getBlockPos())) > io.github.knap43.township.railway.Railways.MAX_DISTANCE) {
            player.sendSystemMessage(Component.translatable("message.township.railway_too_far", name,
                    io.github.knap43.township.railway.Railways.MAX_DISTANCE));
            return;
        }
        for (ConstructionOrder o : hall.orders()) {
            if (o instanceof io.github.knap43.township.railway.RailwayOrder r && r.destination.equals(dest)) {
                player.sendSystemMessage(Component.translatable("message.township.railway_already", name));
                return;
            }
        }
        io.github.knap43.township.railway.Railways.survey(player, level, hall, town);
    }

    private static void placeOrder(ServerPlayer player, TownHallBlockEntity hall, TownAction a) {
        String[] parts = a.text().split(" ", 2);
        Blueprint blueprint = Blueprints.all().get(parts[0]);
        BlockPos[] origin = parts.length == 2 ? decode(parts[1], 1) : null;
        if (blueprint == null || origin == null) return;
        Rotation rotation = Rotation.values()[Math.floorMod(a.arg(), 4)];
        BlockPos[] bounds = blueprint.bounds(origin[0], rotation);
        if (!hall.inTown(bounds[0]) || !hall.inTown(bounds[1])) {
            player.sendSystemMessage(Component.translatable("message.township.outside_town", Township.TOWN_RADIUS));
            return;
        }
        hall.addOrder(blueprint.id, origin[0], rotation);
        player.sendSystemMessage(Component.translatable("message.township.ordered", blueprint.name));
    }

    private static void createSite(ServerPlayer player, TownHallBlockEntity hall, SiteType type, @Nullable BlockPos[] corners) {
        if (corners == null) return;
        BlockPos a = corners[0], b = corners[1];
        if (Math.abs(a.getX() - b.getX()) >= MAX_SITE_SPAN || Math.abs(a.getZ() - b.getZ()) >= MAX_SITE_SPAN
                || Math.abs(a.getY() - b.getY()) >= 96) {
            player.sendSystemMessage(Component.translatable("message.township.site_too_big", MAX_SITE_SPAN));
            return;
        }
        if (!hall.inTown(a) || !hall.inTown(b)) {
            player.sendSystemMessage(Component.translatable("message.township.outside_town", Township.TOWN_RADIUS));
            return;
        }
        WorkSite site = hall.addSite(type, a, b);
        player.sendSystemMessage(Component.translatable("message.township.site_created", site.label()));
    }

    private static Villager villager(ServerLevel level, TownAction a) {
        return level.getEntity(a.target()) instanceof Villager v ? v : null;
    }

    private static Villager worker(ServerLevel level, TownAction a, TownHallBlockEntity hall) {
        Villager v = villager(level, a);
        if (v == null || !v.hasData(TownshipRegistry.WORKER)) return null;
        return hall.getBlockPos().equals(v.getData(TownshipRegistry.WORKER).hall) ? v : null;
    }

    private static List<Villager> workers(ServerLevel level, TownHallBlockEntity hall) {
        BlockPos pos = hall.getBlockPos();
        return level.getEntitiesOfClass(Villager.class, new AABB(pos).inflate(Township.TOWN_RADIUS + 48, 128, Township.TOWN_RADIUS + 48),
                v -> v.hasData(TownshipRegistry.WORKER) && pos.equals(v.getData(TownshipRegistry.WORKER).hall));
    }

    private static int leastBusySite(ServerLevel level, TownHallBlockEntity hall, Job job) {
        if (job.site == null) return -1;
        int best = -1, bestCount = Integer.MAX_VALUE;
        List<Villager> workers = workers(level, hall);
        for (WorkSite s : hall.sites()) {
            if (s.type != job.site) continue;
            int n = (int) workers.stream().filter(v -> v.getData(TownshipRegistry.WORKER).site == s.id).count();
            if (n < bestCount) {
                best = s.id;
                bestCount = n;
            }
        }
        return best;
    }

    public static TownSnapshot snapshot(ServerLevel level, TownHallBlockEntity hall) {
        BlockPos pos = hall.getBlockPos();
        List<TownSnapshot.WorkerRow> rows = new ArrayList<>();
        List<Villager> workers = workers(level, hall);
        workers.sort(Comparator.comparing(v -> Names.of(v.getUUID())));
        for (Villager v : workers) {
            WorkerData d = v.getData(TownshipRegistry.WORKER);
            rows.add(new TownSnapshot.WorkerRow(v.getUUID(), Names.of(v.getUUID()), profession(v), true,
                    d.job.ordinal(), d.site, d.status));
        }
        List<Villager> nearby = level.getEntitiesOfClass(Villager.class, new AABB(pos).inflate(HIRE_RADIUS),
                v -> !v.isBaby() && (!v.hasData(TownshipRegistry.WORKER) || !v.getData(TownshipRegistry.WORKER).hired()));
        nearby.sort(Comparator.comparingDouble(v -> v.distanceToSqr(pos.getCenter())));
        for (Villager v : nearby) {
            rows.add(new TownSnapshot.WorkerRow(v.getUUID(), Names.of(v.getUUID()), profession(v), false, 0, -1,
                    "Lives nearby — not yet hired"));
        }

        List<TownSnapshot.SiteRow> sites = new ArrayList<>();
        for (WorkSite s : hall.sites()) {
            int n = (int) workers.stream().filter(v -> v.getData(TownshipRegistry.WORKER).site == s.id
                    && v.getData(TownshipRegistry.WORKER).job.site == s.type).count();
            sites.add(new TownSnapshot.SiteRow(s.id, s.type.ordinal(), s.min, s.max, n));
        }

        Map<Item, Integer> stock = hall.stock(level);
        List<TownSnapshot.OrderRow> orders = new ArrayList<>();
        Crafting recipes = Crafting.of(level.getRecipeManager(), level.registryAccess());
        for (ConstructionOrder o : hall.orders()) {
            boolean pooled = o.wood() == null;
            Map<Item, Integer> lack = recipes.shortfall(o.remainingCost(level), stock, pooled);
            String status = lack.isEmpty() ? "Materials in stock" : "Short of " + Crafting.describe(lack, pooled, 3);
            orders.add(new TownSnapshot.OrderRow(o.id, o.label(), o.progress(level), status, o.origin, o.rotation.ordinal()));
        }

        List<TownSnapshot.StockRow> stockRows = new ArrayList<>();
        stock.entrySet().stream()
                .sorted(Map.Entry.<Item, Integer>comparingByValue().reversed())
                .forEach(e -> stockRows.add(new TownSnapshot.StockRow(e.getKey(), e.getValue())));

        int[] population = hall.population(level);
        return new TownSnapshot(pos, hall.displayName(), rows, sites, orders, stockRows, hall.containers(level).size(),
                population[0], population[1],
                hall.owner() != null ? hall.settlementName() : "");
    }

    private static String profession(Villager v) {
        if (v.hasData(TownshipRegistry.WORKER) && v.getData(TownshipRegistry.WORKER).hired()) {
            return v.getData(TownshipRegistry.WORKER).job.outfit;
        }
        return BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().getProfession()).getPath();
    }
}
