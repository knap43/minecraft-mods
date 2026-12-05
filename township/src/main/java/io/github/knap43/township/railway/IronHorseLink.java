package io.github.knap43.township.railway;

import io.github.knap43.ironhorse.IHRegistry;
import io.github.knap43.ironhorse.track.Curve;
import io.github.knap43.ironhorse.track.TrackData;
import io.github.knap43.ironhorse.track.TrackGraph;
import io.github.knap43.ironhorse.track.TrackPlanner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Everything Township asks of Iron Horse. Only this class touches Iron Horse's own classes, and it
 * is only ever called when Iron Horse is installed (see {@link Railways#available()}).
 */
final class IronHorseLink {
    private IronHorseLink() {
    }

    static Item trackItem() {
        return IHRegistry.TRACK.get();
    }

    static Item stationItem() {
        return IHRegistry.STATION_ITEM.get();
    }

    /** Puts up a station sign at {@code pos}, facing the track, named for the town it serves; trains turn back there. */
    static void placeStation(ServerLevel level, net.minecraft.core.BlockPos pos, net.minecraft.core.Direction facing, String name) {
        level.setBlock(pos, IHRegistry.STATION.get().defaultBlockState()
                .setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, facing), net.minecraft.world.level.block.Block.UPDATE_ALL);
        TrackData.get(level).putStation(pos, new TrackData.Station(name, 10, true));
    }

    private static Curve curve(Waypoint a, Waypoint b) {
        return Curve.between(a.pos(), a.dir(), b.pos(), b.dir());
    }

    static double length(Waypoint a, Waypoint b) {
        return curve(a, b).length();
    }

    /** Railway Track items one stretch takes, as the Track Layer would charge for it. */
    static int cost(Waypoint a, Waypoint b) {
        return (int) Math.ceil(curve(a, b).length() / TrackPlanner.BLOCKS_PER_ITEM);
    }

    /** Whether Iron Horse would accept this stretch: not too sharp, too steep or too long. */
    static boolean valid(Waypoint a, Waypoint b, double minRadius) {
        Curve c = curve(a, b);
        if (c.length() > TrackPlanner.MAX_LENGTH || c.length() < TrackPlanner.MIN_LENGTH) return false;
        if (a.dir().dot(b.dir()) < 0.05) return false;
        return c.minRadius() >= Math.max(minRadius, TrackPlanner.MIN_RADIUS) && c.maxGrade() <= TrackPlanner.MAX_GRADE * 0.6;
    }

    /** Points every {@code step} blocks along the stretch: {x, y, z, tangent x, tangent z, distance}. */
    static List<double[]> sample(Waypoint a, Waypoint b, double step) {
        Curve c = curve(a, b);
        List<double[]> out = new ArrayList<>();
        int n = Math.max(1, (int) Math.ceil(c.length() / step));
        for (int i = 0; i <= n; i++) {
            double s = c.length() * i / n;
            Vec3 p = c.pointAt(s);
            Vec3 t = c.tangentAt(s);
            double flat = Math.sqrt(t.x * t.x + t.z * t.z);
            out.add(new double[]{p.x, p.y, p.z, t.x / flat, t.z / flat, s});
        }
        return out;
    }

    /** Lays the stretch as track, joining whatever track already ends at either end. */
    static void lay(ServerLevel level, Waypoint a, Waypoint b) {
        TrackData data = TrackData.get(level);
        TrackGraph g = data.graph();
        TrackGraph.Node na = node(g, a);
        TrackGraph.Node nb = node(g, b);
        g.addSegment(na.id, nb.id, curve(a, b));
        data.changed();
    }

    /** Whether the stretch is already down, as track between its two ends. */
    static boolean laid(ServerLevel level, Waypoint a, Waypoint b) {
        TrackGraph g = TrackData.get(level).graph();
        Vec3 mid = curve(a, b).pointAt(curve(a, b).length() / 2);
        TrackGraph.SegmentHit hit = g.segmentNear(mid, 0.5);
        return hit != null && Math.abs(hit.segment().length() - length(a, b)) < 1.0;
    }

    private static TrackGraph.Node node(TrackGraph g, Waypoint w) {
        TrackGraph.Node n = g.nodeNear(w.pos(), 0.75);
        return n != null ? n : g.addNode(w.pos(), w.dir());
    }
}
