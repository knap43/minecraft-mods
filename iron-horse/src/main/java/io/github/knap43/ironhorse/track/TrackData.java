package io.github.knap43.ironhorse.track;

import io.github.knap43.ironhorse.block.SwitchStandBlock;
import io.github.knap43.ironhorse.network.IHNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One dimension's railway, its stations and its switch stands, saved with the world. */
public final class TrackData extends SavedData {
    private static final String NAME = "ironhorse_tracks";

    public static final class Station {
        public String name;
        public int dwellSeconds;
        public boolean terminus;

        public Station(String name, int dwellSeconds, boolean terminus) {
            this.name = name;
            this.dwellSeconds = dwellSeconds;
            this.terminus = terminus;
        }
    }

    /** A station's stopping point on the track. */
    public record StationPoint(BlockPos station, int segment, double s) {
    }

    public record Stand(int node, boolean side) {
    }

    private TrackGraph graph = new TrackGraph();
    private final Map<BlockPos, Station> stations = new HashMap<>();
    private final Map<BlockPos, Stand> stands = new HashMap<>();
    private boolean syncPending;
    private int stationRevision = -1;
    private final Map<BlockPos, StationPoint> stationPoints = new HashMap<>();

    public static TrackData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(TrackData::new, TrackData::load, null), NAME);
    }

    private static TrackData load(CompoundTag tag, HolderLookup.Provider provider) {
        TrackData d = new TrackData();
        d.graph = TrackGraph.load(tag.getCompound("graph"));
        for (Tag raw : tag.getList("stations", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            NbtUtils.readBlockPos(t, "pos").ifPresent(p ->
                    d.stations.put(p, new Station(t.getString("name"), t.getInt("dwell"), t.getBoolean("terminus"))));
        }
        for (Tag raw : tag.getList("stands", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            NbtUtils.readBlockPos(t, "pos").ifPresent(p -> d.stands.put(p, new Stand(t.getInt("node"), t.getBoolean("side"))));
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        tag.put("graph", graph.save());
        ListTag st = new ListTag();
        stations.forEach((p, s) -> {
            CompoundTag t = new CompoundTag();
            t.put("pos", NbtUtils.writeBlockPos(p));
            t.putString("name", s.name);
            t.putInt("dwell", s.dwellSeconds);
            t.putBoolean("terminus", s.terminus);
            st.add(t);
        });
        tag.put("stations", st);
        ListTag sd = new ListTag();
        stands.forEach((p, s) -> {
            CompoundTag t = new CompoundTag();
            t.put("pos", NbtUtils.writeBlockPos(p));
            t.putInt("node", s.node());
            t.putBoolean("side", s.side());
            sd.add(t);
        });
        tag.put("stands", sd);
        return tag;
    }

    public TrackGraph graph() {
        return graph;
    }

    /** Call after changing the railway's shape: saves it and sends it to everyone in the dimension. */
    public void changed() {
        setDirty();
        syncPending = true;
    }

    public void flushSync(ServerLevel level) {
        if (!syncPending) return;
        syncPending = false;
        PacketDistributor.sendToPlayersInDimension(level, new IHNetwork.TrackSync(level.dimension().location(), graph));
    }

    public void sendTo(net.minecraft.server.level.ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new IHNetwork.TrackSync(player.level().dimension().location(), graph));
    }

    // ---------------------------------------------------------------- switches

    /** Sets a switch, tells every client and turns the stands that show it. */
    public void setSwitch(ServerLevel level, int nodeId, boolean side, int index) {
        if (!graph.setSelection(nodeId, side, index)) return;
        setDirty();
        TrackGraph.Node n = graph.node(nodeId);
        PacketDistributor.sendToPlayersInDimension(level,
                new IHNetwork.SwitchSync(level.dimension().location(), nodeId, side, n.selection(side)));
        refreshStands(level, nodeId);
    }

    public void refreshStands(ServerLevel level, int nodeId) {
        stands.forEach((pos, stand) -> {
            if (stand.node() != nodeId || !level.isLoaded(pos)) return;
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof SwitchStandBlock)) return;
            boolean diverging = isDiverging(nodeId, stand.side());
            if (state.getValue(SwitchStandBlock.DIVERGING) != diverging)
                level.setBlock(pos, state.setValue(SwitchStandBlock.DIVERGING, diverging), 3);
        });
    }

    /** Whether a switch is set to any branch but the straightest one. */
    public boolean isDiverging(int nodeId, boolean side) {
        TrackGraph.Node n = graph.node(nodeId);
        if (n == null || n.side(side).size() < 2) return false;
        return n.side(side).get(n.selection(side)) != straightest(n, side);
    }

    public int straightest(TrackGraph.Node n, boolean side) {
        Vec3 arriving = side ? n.axis : n.axis.reverse();
        List<Integer> ordered = graph.branchesLeftToRight(n, side, arriving);
        int best = ordered.get(0);
        double bestTurn = Double.MAX_VALUE;
        for (int id : ordered) {
            TrackGraph.Segment s = graph.segment(id);
            TrackGraph.DirSeg d = new TrackGraph.DirSeg(id, s.a == n.id);
            Vec3 p = graph.point(d, Math.min(8, s.length())).subtract(n.pos);
            double turn = Math.abs(arriving.x * p.z - arriving.z * p.x);
            if (turn < bestTurn) {
                bestTurn = turn;
                best = id;
            }
        }
        return best;
    }

    /** Points a switch at its straight branch, or at the branch that turns most. */
    public void setDiverging(ServerLevel level, int nodeId, boolean side, boolean diverging) {
        TrackGraph.Node n = graph.node(nodeId);
        if (n == null || n.side(side).size() < 2) return;
        int straight = straightest(n, side);
        int target = straight;
        if (diverging) {
            List<Integer> ordered = graph.branchesLeftToRight(n, side, side ? n.axis : n.axis.reverse());
            int first = ordered.get(0), last = ordered.get(ordered.size() - 1);
            target = first == straight ? last : first;
        }
        setSwitch(level, nodeId, side, n.side(side).indexOf(target));
    }

    @Nullable
    public Stand stand(BlockPos pos) {
        return stands.get(pos);
    }

    /** Links a stand to the nearest switch within reach; returns false if there is none. */
    public boolean linkStand(BlockPos pos) {
        Vec3 c = Vec3.atCenterOf(pos);
        TrackGraph.Node best = null;
        double bestD = 10 * 10;
        for (TrackGraph.Node n : graph.nodes()) {
            if (!n.isJunction() || Math.abs(n.pos.y - c.y) > 6) continue;
            double d = Curve.flatDistSq(n.pos, c);
            if (d < bestD) {
                bestD = d;
                best = n;
            }
        }
        if (best == null) {
            stands.remove(pos);
            setDirty();
            return false;
        }
        stands.put(pos, new Stand(best.id, best.plus.size() > 1));
        setDirty();
        return true;
    }

    public void removeStand(BlockPos pos) {
        if (stands.remove(pos) != null) setDirty();
    }

    // ---------------------------------------------------------------- stations

    @Nullable
    public Station station(BlockPos pos) {
        return stations.get(pos);
    }

    public void putStation(BlockPos pos, Station station) {
        stations.put(pos.immutable(), station);
        stationRevision = -1;
        setDirty();
    }

    public void removeStation(BlockPos pos) {
        if (stations.remove(pos) != null) {
            stationRevision = -1;
            setDirty();
        }
    }

    /** Every station's stopping point: the spot on the nearest track beside it. */
    public Map<BlockPos, StationPoint> stationPoints() {
        if (stationRevision != graph.revision()) {
            stationRevision = graph.revision();
            stationPoints.clear();
            stations.keySet().forEach(pos -> {
                TrackGraph.SegmentHit hit = graph.segmentNear(Vec3.atBottomCenterOf(pos), 7);
                if (hit != null) stationPoints.put(pos, new StationPoint(pos, hit.segment().id, hit.s()));
            });
        }
        return stationPoints;
    }

    @Nullable
    public BlockPos stationNear(Vec3 pos, double radius) {
        BlockPos best = null;
        double bestD = radius * radius;
        for (BlockPos p : stations.keySet()) {
            double d = Vec3.atCenterOf(p).distanceToSqr(pos);
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }
}
