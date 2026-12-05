package io.github.knap43.township.town;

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
    /** A generated settlement's name and size; empty for a town a player founded. */
    private String settlementName = "";
    private int tier = -1;
    /** Who has struck the town's people lately, and until when it is held against them. Not saved. */
    private final Map<UUID, Long> hostiles = new java.util.HashMap<>();
    private final List<WorkSite> sites = new ArrayList<>();
    private final List<ConstructionOrder> orders = new ArrayList<>();
    private int nextId = 1;

    private List<BlockPos> containerCache = List.of();
    private long containerCacheTime = Long.MIN_VALUE;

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
        setChanged();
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
        return owner != null || settlementName.isEmpty() ? ownerName : settlementName;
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
        for (Tag t : tag.getList("orders", Tag.TAG_COMPOUND)) orders.add(ConstructionOrder.load((CompoundTag) t));
    }

    static ChunkPos chunkOf(BlockPos pos) {
        return new ChunkPos(pos);
    }
}
