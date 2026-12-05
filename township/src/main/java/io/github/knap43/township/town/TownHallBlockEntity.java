package io.github.knap43.township.town;

import io.github.knap43.township.settlement.PlaceNames;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import io.github.knap43.township.TownshipRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Holds a town: its owner, work sites and construction orders. Workers point at the hall; chests
 * and barrels near it form the town's stockpile.
 */
public class TownHallBlockEntity extends BlockEntity {
    public static final int STORAGE_RADIUS = 12;
    public static final int STORAGE_HEIGHT = 6;

    @Nullable
    private UUID owner;
    private String ownerName = "";
    /** The town's name (a player's town is named when founded) and, for a generated settlement, its size. */
    private String settlementName = "";
    private int tier = -1;
    /** Who has struck the town's people lately, and until when it is held against them. Not saved. */
    private final Map<UUID, Long> hostiles = new java.util.HashMap<>();
    private final List<WorkSite> sites = new ArrayList<>();
    /** Builders out along a railway, far from town: where each was last, and when. */
    private final Map<UUID, Away> away = new java.util.HashMap<>();

    private record Away(BlockPos pos, long time) {
    }

    /** When the hall last loaded: builders away are given time to be found again from then. */
    private long loadedAt;

    /** How far from the hall a railway builder is counted as away. */
    private static final int AWAY = 80;
    private final List<ConstructionOrder> orders = new ArrayList<>();
    private int nextId = 1;

    private List<BlockPos> containerCache = List.of();
    private long containerCacheTime = Long.MIN_VALUE;

    /** How often the town counts its beds and people, and how long between newcomers, in ticks. */
    public static final int CENSUS_INTERVAL = 200, ARRIVAL_INTERVAL = 2400;
    /** The latest count of villagers and beds in town. Not saved: counted afresh after loading. */
    private int townsfolk, beds;
    /** Beds nobody has claimed, and villagers in town who have not found a bed yet. */
    private int freeBeds, homeless;
    private long censusTime = Long.MIN_VALUE, lastArrival;
    /** The day the owner was last told the workers are hungry. Not saved. */
    private long hungerWarned = -1;

    public TownHallBlockEntity(BlockPos pos, BlockState state) {
        super(TownshipRegistry.TOWN_HALL_BE.get(), pos, state);
    }

    // ---- ownership -------------------------------------------------------------------------

    @Nullable
    public UUID owner() {
        return owner;
    }

    public String ownerName() {
        return ownerName;
    }

    public void setOwner(UUID owner, String name) {
        this.owner = owner;
        this.ownerName = name;
        if (owner != null && settlementName.isEmpty() && level != null) settlementName = PlaceNames.generate(level.random);
        setChanged();
        if (level instanceof ServerLevel server) TownIndex.update(server, this);
    }

    /** The longest name a town may be given. */
    public static final int MAX_NAME = 32;

    /** Gives a player's town a new name; a blank or unchanged name leaves it as it is. */
    public void rename(String name) {
        String clean = net.minecraft.util.StringUtil.filterText(name).strip();
        if (clean.length() > MAX_NAME) clean = clean.substring(0, MAX_NAME).strip();
        if (owner == null || clean.isEmpty() || clean.equals(settlementName)) return;
        settlementName = clean;
        setChanged();
        if (level instanceof ServerLevel server) TownIndex.update(server, this);
    }

    /**
     * Hands the town to the player who took it: its people, stockpile, sites and orders are theirs
     * now, and old grudges are forgotten. A settlement keeps its name.
     */
    public void conquer(ServerPlayer conqueror) {
        hostiles.clear();
        setOwner(conqueror.getUUID(), conqueror.getGameProfile().getName());
    }

    /** What the town is called: its name, or for a town not yet named, its owner's town. */
    public Component townName() {
        return settlementName.isEmpty() ? Component.translatable("town.township.owned", ownerName) : Component.literal(settlementName);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null) loadedAt = level.getGameTime();
        // Towns founded before they were named take a name now.
        if (owner != null && settlementName.isEmpty() && level != null) {
            settlementName = PlaceNames.generate(level.random);
            setChanged();
        }
        if (level instanceof ServerLevel server) TownIndex.update(server, this);
    }

    /** True for a generated settlement that governs itself, answering to no player. */
    public boolean isSettlement() {
        return owner == null && !settlementName.isEmpty();
    }

    public String settlementName() {
        return settlementName;
    }

    /** The settlement's size as a {@code SettlementTier} index, or -1 for a player's town. */
    public int tier() {
        return tier;
    }

    /** Who the town answers to, as shown on its screen: its owner, or its own name if it is free. */
    public String displayName() {
        if (owner == null) return settlementName.isEmpty() ? ownerName : settlementName;
        return settlementName.isEmpty() ? ownerName : settlementName + " (" + ownerName + ")";
    }

    /** Sets up a generated settlement's hall: its name, size and work sites. */
    public void foundSettlement(String name, int tier, List<WorkSite> sites) {
        this.settlementName = name;
        this.tier = tier;
        this.sites.clear();
        this.sites.addAll(sites);
        for (WorkSite s : sites) nextId = Math.max(nextId, s.id + 1);
        setChanged();
    }

    public void markHostile(UUID who, long until) {
        hostiles.merge(who, until, Math::max);
    }

    public boolean isHostile(net.minecraft.world.entity.Entity e, long now) {
        Long until = hostiles.get(e.getUUID());
        if (until == null) return false;
        if (until < now) {
            hostiles.remove(e.getUUID());
            return false;
        }
        return true;
    }

    // ---- sites and orders ------------------------------------------------------------------

    public List<WorkSite> sites() {
        return Collections.unmodifiableList(sites);
    }

    @Nullable
    public WorkSite site(int id) {
        for (WorkSite s : sites) if (s.id == id) return s;
        return null;
    }

    public WorkSite addSite(SiteType type, BlockPos a, BlockPos b) {
        WorkSite site = new WorkSite(nextId++, type, a, b);
        sites.add(site);
        setChanged();
        return site;
    }

    public void removeSite(int id) {
        if (sites.removeIf(s -> s.id == id)) setChanged();
    }

    public List<ConstructionOrder> orders() {
        return Collections.unmodifiableList(orders);
    }

    @Nullable
    public ConstructionOrder order(int id) {
        for (ConstructionOrder o : orders) if (o.id == id) return o;
        return null;
    }

    public ConstructionOrder addOrder(String blueprint, BlockPos origin, net.minecraft.world.level.block.Rotation rotation) {
        ConstructionOrder order = new ConstructionOrder(nextId++, blueprint, origin, rotation);
        orders.add(order);
        setChanged();
        return order;
    }

    /** An id for a new order. */
    public int newOrderId() {
        setChanged();
        return nextId++;
    }

    public void addOrder(ConstructionOrder order) {
        orders.add(order);
        setChanged();
    }

    public void removeOrder(int id) {
        if (orders.removeIf(o -> o.id == id)) setChanged();
    }

    public boolean inTown(BlockPos pos) {
        BlockPos hall = getBlockPos();
        int r = io.github.knap43.township.Township.TOWN_RADIUS;
        return Math.abs(pos.getX() - hall.getX()) <= r && Math.abs(pos.getZ() - hall.getZ()) <= r;
    }

    // ---- stockpile -------------------------------------------------------------------------

    /** Chests and barrels within reach of the hall, refreshed every few seconds. */
    public List<BlockPos> containers(ServerLevel level) {
        long now = level.getGameTime();
        // Compared this way round so the never-scanned value cannot overflow into "just scanned".
        if (containerCacheTime != Long.MIN_VALUE && now - containerCacheTime < 100) return containerCache;
        containerCacheTime = now;
        List<BlockPos> found = new ArrayList<>();
        BlockPos hall = getBlockPos();
        int r = STORAGE_RADIUS;
        for (int cx = (hall.getX() - r) >> 4; cx <= (hall.getX() + r) >> 4; cx++) {
            for (int cz = (hall.getZ() - r) >> 4; cz <= (hall.getZ() + r) >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                LevelChunk chunk = level.getChunk(cx, cz);
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof ChestBlockEntity) && !(be instanceof BarrelBlockEntity)) continue;
                    BlockPos p = be.getBlockPos();
                    if (Math.abs(p.getX() - hall.getX()) <= r && Math.abs(p.getZ() - hall.getZ()) <= r
                            && Math.abs(p.getY() - hall.getY()) <= STORAGE_HEIGHT) {
                        found.add(p.immutable());
                    }
                }
            }
        }
        containerCache = found;
        return found;
    }

    @Nullable
    public static Container container(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof Container c && (c instanceof ChestBlockEntity || c instanceof BarrelBlockEntity) ? c : null;
    }

    /** Everything in the stockpile, by item. */
    public Map<Item, Integer> stock(ServerLevel level) {
        Map<Item, Integer> totals = new LinkedHashMap<>();
        for (BlockPos pos : containers(level)) {
            Container c = container(level, pos);
            if (c == null) continue;
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                if (!s.isEmpty()) totals.merge(s.getItem(), s.getCount(), Integer::sum);
            }
        }
        return totals;
    }

    /** Nearest container holding something {@code want} accepts. */
    @Nullable
    public BlockPos findContaining(ServerLevel level, Vec3 from, Predicate<ItemStack> want) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : containers(level)) {
            Container c = container(level, pos);
            if (c == null) continue;
            boolean has = false;
            for (int i = 0; i < c.getContainerSize() && !has; i++) {
                ItemStack s = c.getItem(i);
                has = !s.isEmpty() && want.test(s);
            }
            double d = pos.distToCenterSqr(from);
            if (has && d < bestDist) {
                best = pos;
                bestDist = d;
            }
        }
        return best;
    }

    /** Nearest container with room for at least part of {@code stack}. */
    @Nullable
    public BlockPos findSpaceFor(ServerLevel level, Vec3 from, ItemStack stack) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : containers(level)) {
            Container c = container(level, pos);
            if (c == null || !hasSpace(c, stack)) continue;
            double d = pos.distToCenterSqr(from);
            if (d < bestDist) {
                best = pos;
                bestDist = d;
            }
        }
        return best;
    }

    public static boolean hasSpace(Container c, ItemStack stack) {
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (s.isEmpty()) return true;
            if (ItemStack.isSameItemSameComponents(s, stack) && s.getCount() < s.getMaxStackSize()) return true;
        }
        return false;
    }

    // ---- population ------------------------------------------------------------------------

    /**
     * Every bed in town is room for one more villager. While some stand empty, a newcomer comes to
     * live in the town every couple of minutes, arriving at the hall, until all of them are taken.
     */
    public static void serverTick(Level level, BlockPos pos, BlockState state, TownHallBlockEntity hall) {
        if (level instanceof ServerLevel server && server.getGameTime() % 100 == 0) hall.keepRailwayLoaded(server);
        if (!(level instanceof ServerLevel server) || server.getGameTime() % CENSUS_INTERVAL != 0) return;
        hall.census(server);
        long now = server.getGameTime();
        // Only a bed no villager has claimed is room for one more, counting those still looking for
        // one: a villager away from town, or not loaded, keeps its claim on its bed.
        if (hall.freeBeds <= hall.homeless || hall.townsfolk >= hall.beds || now - hall.lastArrival < ARRIVAL_INTERVAL) return;
        if (hall.welcomeNewcomer(server)) hall.lastArrival = now;
    }

    /**
     * While a railway is being built, keeps its railhead loaded, and the places its builders were
     * last seen, so that work goes on out there while the town itself is loaded.
     */
    private void keepRailwayLoaded(ServerLevel level) {
        boolean building = !orders.isEmpty() && orders.get(0) instanceof io.github.knap43.township.railway.RailwayOrder;
        if (building && io.github.knap43.township.railway.Railways.available()) {
            io.github.knap43.township.railway.Railways.keepLoaded(level, ((io.github.knap43.township.railway.RailwayOrder) orders.get(0)).workSite());
        }
        long now = level.getGameTime();
        if (away.values().removeIf(a -> now - Math.max(a.time, loadedAt) > 2400)) setChanged();
        if (!io.github.knap43.township.railway.Railways.available()) return;
        for (Away a : away.values()) io.github.knap43.township.railway.Railways.keepLoaded(level, a.pos);
    }

    /** Notes where a builder is while it is far from town on a railway, and keeps the land around it loaded. */
    public void noteAway(net.minecraft.world.entity.npc.Villager builder, ServerLevel level) {
        boolean far = !builder.blockPosition().closerThan(getBlockPos(), AWAY);
        boolean railway = !orders.isEmpty() && orders.get(0) instanceof io.github.knap43.township.railway.RailwayOrder;
        if (far && railway && io.github.knap43.township.railway.Railways.available()) {
            io.github.knap43.township.railway.Railways.keepLoaded(level, builder.blockPosition());
            Away before = away.put(builder.getUUID(), new Away(builder.blockPosition().immutable(), level.getGameTime()));
            if (before == null || !before.pos.equals(builder.blockPosition())) setChanged();
        } else if (away.remove(builder.getUUID()) != null) {
            setChanged();
        }
    }

    /** {@code {townsfolk, beds}}: how many villagers live in town, and how many beds it has. */
    public int[] population(ServerLevel level) {
        if (censusTime == Long.MIN_VALUE || level.getGameTime() - censusTime >= CENSUS_INTERVAL) census(level);
        return new int[]{townsfolk, beds};
    }

    /** Counts the beds and villagers in the town's loaded chunks. */
    private void census(ServerLevel level) {
        censusTime = level.getGameTime();
        BlockPos hall = getBlockPos();
        int r = io.github.knap43.township.Township.TOWN_RADIUS;
        int count = 0, free = 0;
        for (int cx = (hall.getX() - r) >> 4; cx <= (hall.getX() + r) >> 4; cx++) {
            for (int cz = (hall.getZ() - r) >> 4; cz <= (hall.getZ() + r) >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                for (var poi : level.getPoiManager().getInChunk(t -> t.is(PoiTypes.HOME), new ChunkPos(cx, cz), PoiManager.Occupancy.ANY).toList()) {
                    if (!inTown(poi.getPos()) || Math.abs(poi.getPos().getY() - hall.getY()) > 64) continue;
                    count++;
                    if (poi.hasSpace()) free++;
                }
            }
        }
        beds = count;
        freeBeds = free;
        List<Villager> folk = level.getEntitiesOfClass(Villager.class, new AABB(hall).inflate(r, 64, r), v -> v.isAlive() && inTown(v.blockPosition()));
        // Hired villagers out of town, such as railway builders and soldiers, still live here.
        int out = 0;
        for (Away a : away.values()) if (!inTown(a.pos)) out++;
        townsfolk = folk.size() + out;
        homeless = 0;
        for (Villager v : folk) {
            if (v.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.HOME).isEmpty()) homeless++;
        }
    }

    /** Tells the owner, once a day at most, that the workers have nothing to eat. */
    public void warnHungry(ServerLevel level) {
        long today = level.getDayTime() / 24000L;
        if (hungerWarned == today) return;
        hungerWarned = today;
        if (owner != null && level.getServer().getPlayerList().getPlayer(owner) instanceof ServerPlayer player) {
            player.sendSystemMessage(Component.translatable("message.township.hungry"));
        }
    }

    /** A villager comes to live in the town, arriving beside the hall. */
    private boolean welcomeNewcomer(ServerLevel level) {
        BlockPos spot = arrivalSpot(level);
        if (spot == null) return false;
        Villager v = EntityType.VILLAGER.create(level);
        if (v == null) return false;
        v.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, level.random.nextFloat() * 360.0F, 0.0F);
        v.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), MobSpawnType.EVENT, null);
        v.setVillagerData(v.getVillagerData().setType(VillagerType.byBiome(level.getBiome(spot))));
        level.addFreshEntityWithPassengers(v);
        townsfolk++;
        homeless++;
        if (owner != null && level.getServer().getPlayerList().getPlayer(owner) instanceof ServerPlayer player) {
            player.sendSystemMessage(Component.translatable("message.township.newcomer", townsfolk, beds));
        }
        return true;
    }

    /** The nearest place around the hall with a floor to stand on and room above it. */
    @Nullable
    private BlockPos arrivalSpot(ServerLevel level) {
        BlockPos hall = getBlockPos();
        for (int d = 1; d <= 4; d++) {
            for (int dx = -d; dx <= d; dx++) {
                for (int dz = -d; dz <= d; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != d) continue;
                    for (int dy = -2; dy <= 2; dy++) {
                        BlockPos p = hall.offset(dx, dy, dz);
                        if (level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                                && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                                && level.getFluidState(p).isEmpty()
                                && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) return p;
                    }
                }
            }
        }
        return null;
    }

    // ---- persistence -----------------------------------------------------------------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) tag.putUUID("owner", owner);
        tag.putString("ownerName", ownerName);
        if (!settlementName.isEmpty()) {
            tag.putString("settlement", settlementName);
            tag.putInt("tier", tier);
        }
        tag.putInt("nextId", nextId);
        ListTag siteList = new ListTag();
        for (WorkSite s : sites) siteList.add(s.save());
        tag.put("sites", siteList);
        ListTag orderList = new ListTag();
        for (ConstructionOrder o : orders) orderList.add(o.save());
        tag.put("orders", orderList);
        ListTag awayList = new ListTag();
        away.forEach((who, a) -> {
            CompoundTag t = new CompoundTag();
            t.putUUID("who", who);
            t.putLong("pos", a.pos.asLong());
            t.putLong("time", a.time);
            awayList.add(t);
        });
        if (!awayList.isEmpty()) tag.put("away", awayList);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        ownerName = tag.getString("ownerName");
        settlementName = tag.getString("settlement");
        tier = tag.contains("tier") ? tag.getInt("tier") : -1;
        nextId = Math.max(1, tag.getInt("nextId"));
        sites.clear();
        for (Tag t : tag.getList("sites", Tag.TAG_COMPOUND)) sites.add(WorkSite.load((CompoundTag) t));
        orders.clear();
        for (Tag t : tag.getList("orders", Tag.TAG_COMPOUND)) {
            ConstructionOrder o = ConstructionOrder.load((CompoundTag) t);
            if (o != null) orders.add(o);
        }
        away.clear();
        for (Tag t : tag.getList("away", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (c.hasUUID("who")) away.put(c.getUUID("who"), new Away(BlockPos.of(c.getLong("pos")), c.getLong("time")));
        }
    }

    static ChunkPos chunkOf(BlockPos pos) {
        return new ChunkPos(pos);
    }
}
