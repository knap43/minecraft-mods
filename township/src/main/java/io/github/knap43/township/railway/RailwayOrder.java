package io.github.knap43.township.railway;

import io.github.knap43.township.blueprint.Blueprint;
import io.github.knap43.township.crafting.Woods;
import io.github.knap43.township.town.ConstructionOrder;
import io.github.knap43.township.town.TownHallBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * A railway to another town, built a stretch at a time from this town's edge outwards. On each
 * stretch the builders first shape the ground: they cut a way through rises, bank up hollows with
 * earth or stone, and carry the line over water and deep valleys on a timber trestle. Then they
 * lay the track, Iron Horse's own, and move on to the next stretch.
 */
public final class RailwayOrder extends ConstructionOrder {
    /** Headroom cut above the track bed. */
    private static final int HEADROOM = 6;
    /** Half the width of the bed the track lies on, and of the way cut for the trains. */
    private static final double BED = 2.0, SIDE = 3.0;
    /** Deepest a hollow is banked up with earth; deeper ones, and water, are bridged. */
    private static final int MAX_FILL = 5;
    private static final int MAX_PILLAR = 16, PILLAR_EVERY = 8;
    /** Stretches ahead whose track a builder takes along, to save trips. */
    private static final int TRACK_AHEAD = 3;
    /** What banks are made of, whichever the town has. */
    private static final List<Item> FILL = List.of(Items.DIRT, Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.STONE,
            Items.ANDESITE, Items.DIORITE, Items.GRANITE, Items.TUFF, Items.COARSE_DIRT, Items.NETHERRACK, Items.MUD);
    private static final BlockState FILL_MARK = Blocks.DIRT.defaultBlockState();

    public final BlockPos hall;
    public final BlockPos destination;
    public final String destinationName;
    private final List<Waypoint> waypoints;
    /** The stretch being built; all before it are laid. */
    private int piece;
    /** Whether the station sign at this end of the line, and at the far end, is up. */
    private boolean nearStation, farStation;
    /** How far in from the end of the line a station stands, so a train stopping there clears the buffers. */
    private static final double STATION_IN = 10;

    private List<Blueprint.Placement> works;
    private int worksPiece = -1;
    private final Set<BlockPos> fill = new HashSet<>();
    private final Set<BlockPos> pillars = new HashSet<>();
    private List<BlockPos> route;
    private Item fillChoice = Items.DIRT;
    private long fillChoiceTime = Long.MIN_VALUE;

    public RailwayOrder(int id, BlockPos hall, BlockPos destination, String destinationName, List<Waypoint> waypoints) {
        super(id, "railway", BlockPos.containing(waypoints.get(0).pos()), Rotation.NONE);
        this.hall = hall;
        this.destination = destination;
        this.destinationName = destinationName;
        this.waypoints = List.copyOf(waypoints);
    }

    private int pieces() {
        return waypoints.size() - 1;
    }

    private Waypoint a() {
        return waypoints.get(piece);
    }

    private Waypoint b() {
        return waypoints.get(piece + 1);
    }

    @Override
    public String name() {
        return "Railway to " + destinationName;
    }

    @Override
    public String label() {
        return "railway:" + destinationName;
    }

    @Override
    public Component finishedMessage(String builder) {
        return Component.translatable("message.township.railway_done", destinationName, builder);
    }

    public double totalLength() {
        double sum = 0;
        for (int i = 0; i < pieces(); i++) sum += IronHorseLink.length(waypoints.get(i), waypoints.get(i + 1));
        return sum;
    }

    public int totalTrack() {
        int sum = 0;
        for (int i = 0; i < pieces(); i++) sum += IronHorseLink.cost(waypoints.get(i), waypoints.get(i + 1));
        return sum;
    }

    /** Where the stretch being built begins. */
    public BlockPos railhead() {
        return BlockPos.containing(a().pos());
    }

    /** The middle of the stretch being built. */
    public BlockPos workSite() {
        if (piece >= pieces()) return railhead();
        return BlockPos.containing(a().pos().add(b().pos()).scale(0.5));
    }

    // ---- the ground works of the stretch in hand ---------------------------------------------

    /**
     * Works out what the stretch in hand needs done to the ground, once its chunks are loaded.
     *
     * @return true when ready to work on
     */
    public boolean prepare(ServerLevel level) {
        if (piece >= pieces()) return true;
        if (works != null && worksPiece == piece) return true;
        Waypoint a = a(), b = b();
        List<double[]> samples = IronHorseLink.sample(a, b, 0.5);
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (double[] p : samples) {
            minX = Math.min(minX, (int) Math.floor(p[0]) - 4);
            maxX = Math.max(maxX, (int) Math.floor(p[0]) + 4);
            minZ = Math.min(minZ, (int) Math.floor(p[2]) - 4);
            maxZ = Math.max(maxZ, (int) Math.floor(p[2]) + 4);
        }
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) return false;
            }
        }

        // Each column across the way, with the height of the bed there and how far off the centre it is.
        record Column(int x, int z, int groundY, double off, double along) {
        }
        Map<Long, Column> columns = new LinkedHashMap<>();
        for (double[] p : samples) {
            double perpX = -p[4], perpZ = p[3];
            int groundY = (int) Math.floor(p[1] - 0.2);
            for (double off = -SIDE; off <= SIDE + 1e-6; off += 0.5) {
                int x = (int) Math.floor(p[0] + perpX * off), z = (int) Math.floor(p[2] + perpZ * off);
                long key = ((long) x << 32) | (z & 0xffffffffL);
                Column old = columns.get(key);
                if (old == null || Math.abs(off) < Math.abs(old.off)) columns.put(key, new Column(x, z, groundY, off, p[5]));
            }
        }

        fill.clear();
        pillars.clear();
        List<Blueprint.Placement> list = new ArrayList<>();
        Map<BlockPos, Double> along = new HashMap<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (Column c : columns.values()) {
            for (int y = c.groundY + 1; y <= c.groundY + HEADROOM; y++) add(list, along, new BlockPos(c.x, y, c.z), Blocks.AIR.defaultBlockState(), c.along);
            if (Math.abs(c.off) > BED) continue;
            BlockPos top = new BlockPos(c.x, c.groundY, c.z);
            if (ground(level, top, level.getBlockState(top))) continue;
            int bottom = Integer.MIN_VALUE, water = 0;
            for (int y = c.groundY - 1; y >= Math.max(level.getMinBuildHeight(), c.groundY - MAX_PILLAR - 1); y--) {
                BlockState s = level.getBlockState(m.set(c.x, y, c.z));
                if (!s.getFluidState().isEmpty()) water++;
                if (ground(level, m, s)) {
                    bottom = y;
                    break;
                }
            }
            int gap = bottom == Integer.MIN_VALUE ? Integer.MAX_VALUE : c.groundY - bottom - 1;
            if (gap <= MAX_FILL && water < 2) {
                for (int y = bottom + 1; y <= c.groundY; y++) {
                    BlockPos pos = new BlockPos(c.x, y, c.z);
                    fill.add(pos);
                    add(list, along, pos, FILL_MARK, c.along);
                }
            } else {
                add(list, along, top, Blocks.OAK_PLANKS.defaultBlockState(), c.along);
                if (bottom != Integer.MIN_VALUE && Math.abs(c.off) <= 1.0 && Math.floorMod(Math.round(c.along), PILLAR_EVERY) == 0) {
                    for (int y = bottom + 1; y < c.groundY; y++) {
                        BlockPos pos = new BlockPos(c.x, y, c.z);
                        pillars.add(pos);
                        add(list, along, pos, Blocks.OAK_LOG.defaultBlockState(), c.along);
                    }
                }
            }
        }
        // Bottom up, and from this end to the far one, so the way is built out from what stands.
        list.sort(Comparator.<Blueprint.Placement>comparingInt(p -> p.pos().getY()).thenComparingDouble(p -> along.get(p.pos())));
        works = list;
        worksPiece = piece;
        return true;
    }

    private void add(List<Blueprint.Placement> list, Map<BlockPos, Double> along, BlockPos pos, BlockState state, double s) {
        if (along.putIfAbsent(pos, s) != null) return;
        String wood = wood();
        list.add(new Blueprint.Placement(pos, wood == null ? state : Woods.remap(state, wood), false, false));
    }

    /** Firm ground the bed can lie on: anything solid but a tree. */
    private static boolean ground(ServerLevel level, BlockPos pos, BlockState s) {
        return !s.isAir() && s.getFluidState().isEmpty() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS)
                && s.isFaceSturdy(level, pos, Direction.UP);
    }

    @Override
    public List<Blueprint.Placement> placements() {
        return works != null && worksPiece == piece ? works : List.of();
    }

    @Override
    public boolean needsWood() {
        if (wood() != null) return false;
        for (Blueprint.Placement p : placements()) if (Woods.woodOf(p.state().getBlock()) != null) return true;
        return false;
    }

    @Override
    public void chooseWood(String wood) {
        super.chooseWood(wood);
        works = null;
    }

    @Override
    public boolean leaveAlone(ServerLevel level, BlockPos pos, BlockState world) {
        return obstructed(level, pos, world) || !Railways.natural(world);
    }

    @Override
    public boolean mustClear(ServerLevel level, BlockState world, Blueprint.Placement p) {
        if (fill.contains(p.pos())) {
            return !world.isAir() && world.getFluidState().isEmpty() && !world.canBeReplaced() && !ground(level, p.pos(), world);
        }
        return super.mustClear(level, world, p);
    }

    @Override
    public boolean mustPlace(ServerLevel level, BlockState world, Blueprint.Placement p) {
        if (fill.contains(p.pos())) return !ground(level, p.pos(), world);
        return super.mustPlace(level, world, p);
    }

    @Override
    protected boolean placeable(ServerLevel level, Blueprint.Placement p) {
        if (!fill.contains(p.pos()) && !pillars.contains(p.pos())) return true;
        BlockPos below = p.pos().below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }

    @Override
    public Item costOf(ServerLevel level, Blueprint.Placement p) {
        if (!fill.contains(p.pos())) return super.costOf(level, p);
        // Banks are built of whichever earth or stone the town has most of.
        if (level.getGameTime() - fillChoiceTime > 200) {
            fillChoiceTime = level.getGameTime();
            if (level.getBlockEntity(hall) instanceof TownHallBlockEntity h) {
                Map<Item, Integer> stock = h.stock(level);
                Item best = Items.DIRT;
                int most = 0;
                for (Item item : FILL) {
                    int n = stock.getOrDefault(item, 0);
                    if (n > most) {
                        most = n;
                        best = item;
                    }
                }
                fillChoice = best;
            }
        }
        return fillChoice;
    }

    @Override
    public Item material(ServerLevel level, Blueprint.Placement p, Predicate<Item> has) {
        if (fill.contains(p.pos())) for (Item item : FILL) if (has.test(item)) return item;
        return costOf(level, p);
    }

    @Override
    public BlockState stateFor(Blueprint.Placement p, Item material) {
        if (fill.contains(p.pos()) && Block.byItem(material) != Blocks.AIR) return Block.byItem(material).defaultBlockState();
        return p.state();
    }

    @Override
    public Blueprint.Placement nextPlace(ServerLevel level, UUID who, long now, Predicate<Item> affordable) {
        return super.nextPlace(level, who, now, item -> affordable.test(item) || (FILL.contains(item) && FILL.stream().anyMatch(affordable)));
    }

    @Override
    public boolean uses(Item item) {
        if (FILL.contains(item) || item == Railways.trackItem() || item == Railways.stationItem()) return true;
        return Woods.woodOf(item) != null && (new net.minecraft.world.item.ItemStack(item).is(ItemTags.PLANKS)
                || new net.minecraft.world.item.ItemStack(item).is(ItemTags.LOGS));
    }

    @Override
    public Map<Item, Integer> remainingCost(ServerLevel level) {
        Map<Item, Integer> out = super.remainingCost(level);
        int track = 0;
        for (int i = piece; i < Math.min(pieces(), piece + 1 + TRACK_AHEAD); i++) {
            track += IronHorseLink.cost(waypoints.get(i), waypoints.get(i + 1));
        }
        if (track > 0) out.merge(Railways.trackItem(), track, Integer::sum);
        int stations = (nearStation ? 0 : 1) + (farStation || piece < pieces() - 1 - TRACK_AHEAD ? 0 : 1);
        if (stations > 0) out.merge(Railways.stationItem(), stations, Integer::sum);
        return out;
    }

    // ---- laying the track ----------------------------------------------------------------------

    /** Whether the ground of the stretch in hand is ready for its track; trestle legs are not waited for. */
    public boolean groundReady(ServerLevel level) {
        if (piece >= pieces() || !prepare(level)) return false;
        for (Blueprint.Placement p : works) {
            if (pillars.contains(p.pos())) continue;
            BlockState world = level.getBlockState(p.pos());
            if (leaveAlone(level, p.pos(), world) && !world.canBeReplaced()) continue;
            if (mustClear(level, world, p) || mustPlace(level, world, p)) return false;
        }
        return true;
    }

    /** Railway Track the stretch in hand takes. */
    public int pieceTrack() {
        return piece >= pieces() ? 0 : IronHorseLink.cost(a(), b());
    }

    /** Lays the stretch in hand and moves on to the next. */
    public void layPiece(ServerLevel level) {
        if (piece >= pieces()) return;
        if (!IronHorseLink.laid(level, a(), b())) IronHorseLink.lay(level, a(), b());
        piece++;
        works = null;
        fill.clear();
        pillars.clear();
    }

    @Override
    public boolean isComplete(ServerLevel level) {
        return piece >= pieces() && nearStation && farStation;
    }

    // ---- stations ----------------------------------------------------------------------------

    /**
     * Which end's station is due: this end's once the first stretch is down, the far end's once the
     * last is. Null when neither is.
     */
    @Nullable
    public Boolean stationDue() {
        if (piece >= 1 && !nearStation) return false;
        if (piece >= pieces() && !farStation) return true;
        return null;
    }

    /** The point on the line, a little in from its end, that the station at that end stands beside. */
    public net.minecraft.world.phys.Vec3 stationPoint(boolean far) {
        Waypoint w = far ? waypoints.get(waypoints.size() - 1) : waypoints.get(0);
        double sign = far ? -1 : 1;
        return w.pos().add(w.dx() * STATION_IN * sign, 0, w.dz() * STATION_IN * sign);
    }

    /**
     * Puts up the station at one end, beside the line on firm ground, named for the town it serves.
     *
     * @return true if it went up; false if there was nowhere for it, in which case that end goes without
     */
    public boolean placeStation(ServerLevel level, boolean far, String name) {
        Waypoint w = far ? waypoints.get(waypoints.size() - 1) : waypoints.get(0);
        net.minecraft.world.phys.Vec3 p = stationPoint(far);
        double perpX = -w.dz(), perpZ = w.dx();
        int bedY = (int) Math.round(p.y);
        BlockPos found = null;
        Direction facing = Direction.NORTH;
        search:
        for (int dist = 3; dist <= 5; dist++) {
            for (int side : new int[]{1, -1}) {
                int x = (int) Math.floor(p.x + perpX * side * dist), z = (int) Math.floor(p.z + perpZ * side * dist);
                for (int dy : new int[]{0, 1, -1}) {
                    BlockPos pos = new BlockPos(x, bedY + dy, z);
                    BlockState at = level.getBlockState(pos);
                    if ((at.isAir() || at.canBeReplaced()) && at.getFluidState().isEmpty()
                            && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                            && level.getBlockState(pos.above()).isAir()) {
                        found = pos;
                        facing = Direction.getNearest(-perpX * side, 0, -perpZ * side);
                        break search;
                    }
                }
            }
        }
        // Marked done only once it stands (or cannot), so nothing half-done is ever recorded as done.
        if (found != null) IronHorseLink.placeStation(level, found, facing, name);
        if (far) farStation = true;
        else nearStation = true;
        return found != null;
    }

    @Override
    public int progress(ServerLevel level) {
        double done = 0, total = 0;
        for (int i = 0; i < pieces(); i++) {
            double len = IronHorseLink.length(waypoints.get(i), waypoints.get(i + 1));
            total += len;
            if (i < piece) done += len;
        }
        return total <= 0 ? 100 : (int) (done * 100 / total);
    }

    // ---- getting about -------------------------------------------------------------------------

    private List<BlockPos> route() {
        if (route == null) {
            route = new ArrayList<>();
            for (int i = 0; i < pieces(); i++) {
                for (double[] p : IronHorseLink.sample(waypoints.get(i), waypoints.get(i + 1), 4)) {
                    BlockPos pos = new BlockPos((int) Math.floor(p[0]), (int) Math.round(p[1]), (int) Math.floor(p[2]));
                    if (route.isEmpty() || !route.get(route.size() - 1).equals(pos)) route.add(pos);
                }
            }
        }
        return route;
    }

    private int nearest(BlockPos pos) {
        List<BlockPos> r = route();
        int best = 0;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < r.size(); i++) {
            double d = r.get(i).distSqr(pos);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    /**
     * The next place to make for on the way from {@code from} to {@code to}, along the line: the
     * graded way is the one sure path between the railhead and home.
     */
    @Nullable
    public BlockPos stepToward(BlockPos from, BlockPos to) {
        List<BlockPos> r = route();
        if (r.isEmpty()) return null;
        int i = nearest(from), j = nearest(to);
        if (Math.abs(j - i) <= 2) return null;
        return r.get(i + Integer.signum(j - i) * Math.min(6, Math.abs(j - i)));
    }

    // ---- persistence ---------------------------------------------------------------------------

    @Override
    public CompoundTag save() {
        CompoundTag tag = super.save();
        tag.putString("kind", "railway");
        tag.putLong("hall", hall.asLong());
        tag.putLong("destination", destination.asLong());
        tag.putString("destinationName", destinationName);
        tag.putInt("piece", piece);
        tag.putBoolean("nearStation", nearStation);
        tag.putBoolean("farStation", farStation);
        ListTag list = new ListTag();
        for (Waypoint w : waypoints) list.add(w.save());
        tag.put("waypoints", list);
        return tag;
    }

    @Nullable
    public static RailwayOrder load(CompoundTag tag) {
        List<Waypoint> waypoints = new ArrayList<>();
        for (Tag t : tag.getList("waypoints", Tag.TAG_COMPOUND)) waypoints.add(Waypoint.load((CompoundTag) t));
        if (waypoints.size() < 2) return null;
        RailwayOrder order = new RailwayOrder(tag.getInt("id"), BlockPos.of(tag.getLong("hall")), BlockPos.of(tag.getLong("destination")),
                tag.getString("destinationName"), waypoints);
        order.piece = Math.max(0, Math.min(order.pieces(), tag.getInt("piece")));
        order.nearStation = tag.getBoolean("nearStation");
        order.farStation = tag.getBoolean("farStation");
        if (tag.contains("wood") && Woods.ALL.contains(tag.getString("wood"))) order.chooseWood(tag.getString("wood"));
        return order;
    }
}
