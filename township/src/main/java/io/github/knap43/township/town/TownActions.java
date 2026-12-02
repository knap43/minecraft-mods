package io.github.knap43.township.town;

import io.github.knap43.township.Township;
import io.github.knap43.township.TownshipRegistry;
import io.github.knap43.township.appearance.Names;
import io.github.knap43.township.blueprint.Blueprints;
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
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Server side of the town hall screen. */
public final class TownActions {
    public static final int REFRESH = 0, HIRE = 1, DISMISS = 2, SET_JOB = 3, SET_SITE = 4, CREATE_SITE = 5,
            DELETE_SITE = 6, GET_ROD = 7, GET_PLAN = 8, CANCEL_ORDER = 9;

    /** How far from the hall villagers can be hired. */
    public static final int HIRE_RADIUS = 32;
    private static final int MAX_SITE_SPAN = 64;

    private TownActions() {
    }

    private static boolean mayManage(ServerPlayer player, TownHallBlockEntity hall) {
        if (hall.owner() == null) {
            hall.setOwner(player.getUUID(), player.getGameProfile().getName());
            return true;
        }
        return hall.owner().equals(player.getUUID()) || player.hasPermissions(2);
    }

    public static void open(ServerPlayer player, TownHallBlockEntity hall) {
        if (!mayManage(player, hall)) {
            player.displayClientMessage(Component.translatable("message.township.not_yours", hall.ownerName()), true);
            return;
        }
        PacketDistributor.sendToPlayer(player, snapshot(player.serverLevel(), hall));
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
            case CREATE_SITE -> createSite(player, hall, SiteType.byIndex(a.arg()));
            case DELETE_SITE -> hall.removeSite(a.arg());
            case GET_ROD -> give(player, new ItemStack(TownshipRegistry.SURVEY_ROD.get()));
            case GET_PLAN -> {
                if (Blueprints.get(a.text()) != null) {
                    ItemStack plan = new ItemStack(TownshipRegistry.CONSTRUCTION_PLAN.get());
                    plan.set(TownshipRegistry.BLUEPRINT.get(), a.text());
                    plan.set(TownshipRegistry.TOWN.get(), hall.getBlockPos());
                    give(player, plan);
                }
            }
            case CANCEL_ORDER -> hall.removeOrder(a.arg());
            default -> {
            }
        }
        PacketDistributor.sendToPlayer(player, snapshot(level, hall));
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    private static void createSite(ServerPlayer player, TownHallBlockEntity hall, SiteType type) {
        ItemStack rod = findRod(player);
        if (rod == null) {
            player.sendSystemMessage(Component.translatable("message.township.need_rod"));
            return;
        }
        BlockPos a = rod.get(TownshipRegistry.CORNER_A.get());
        BlockPos b = rod.get(TownshipRegistry.CORNER_B.get());
        if (a == null || b == null) {
            player.sendSystemMessage(Component.translatable("message.township.need_corners"));
            return;
        }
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
        rod.remove(TownshipRegistry.CORNER_A.get());
        rod.remove(TownshipRegistry.CORNER_B.get());
        player.sendSystemMessage(Component.translatable("message.township.site_created", site.label()));
    }

    private static ItemStack findRod(ServerPlayer player) {
        for (ItemStack s : player.getInventory().items) {
            if (s.is(TownshipRegistry.SURVEY_ROD.get()) && s.has(TownshipRegistry.CORNER_A.get())) return s;
        }
        if (player.getOffhandItem().is(TownshipRegistry.SURVEY_ROD.get())) return player.getOffhandItem();
        return null;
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
        for (ConstructionOrder o : hall.orders()) {
            StringBuilder need = new StringBuilder();
            int shown = 0;
            for (Map.Entry<Item, Integer> e : o.remainingCost(level).entrySet()) {
                int lack = e.getValue() - stock.getOrDefault(e.getKey(), 0);
                if (lack <= 0) continue;
                if (shown++ == 3) {
                    need.append(", …");
                    break;
                }
                if (need.length() > 0) need.append(", ");
                need.append(lack).append(' ').append(new ItemStack(e.getKey()).getHoverName().getString());
            }
            String status = need.length() == 0 ? "Materials in stock" : "Short of " + need;
            orders.add(new TownSnapshot.OrderRow(o.id, o.blueprintId, o.progress(level), status));
        }

        List<TownSnapshot.StockRow> stockRows = new ArrayList<>();
        stock.entrySet().stream()
                .sorted(Map.Entry.<Item, Integer>comparingByValue().reversed())
                .forEach(e -> stockRows.add(new TownSnapshot.StockRow(e.getKey(), e.getValue())));

        return new TownSnapshot(pos, hall.ownerName(), rows, sites, orders, stockRows, hall.containers(level).size());
    }

    private static String profession(Villager v) {
        return BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().getProfession()).getPath();
    }
}
