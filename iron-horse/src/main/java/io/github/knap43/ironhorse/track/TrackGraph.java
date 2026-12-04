package io.github.knap43.ironhorse.track;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The railway of one dimension: nodes joined by curved segments. A node has an axis; segments leave it
 * on its plus side (along the axis) or its minus side (against it). A train arriving on one side carries
 * on out of the other, and where a side has more than one segment the node is a switch whose selection
 * says which one.
 */
public final class TrackGraph {
    public static final class Node {
        public final int id;
        public final Vec3 pos;
        public final Vec3 axis;
        final List<Integer> plus = new ArrayList<>();
        final List<Integer> minus = new ArrayList<>();
        int selPlus, selMinus;

        Node(int id, Vec3 pos, Vec3 axis) {
            this.id = id;
            this.pos = pos;
            this.axis = axis;
        }

        public List<Integer> side(boolean plusSide) {
            return plusSide ? plus : minus;
        }

        public int selection(boolean plusSide) {
            List<Integer> l = side(plusSide);
            if (l.isEmpty()) return 0;
            return Math.floorMod(plusSide ? selPlus : selMinus, l.size());
        }

        public boolean isJunction() {
            return plus.size() > 1 || minus.size() > 1;
        }

        public boolean isEmpty() {
            return plus.isEmpty() && minus.isEmpty();
        }
    }

    public static final class Segment {
        public final int id;
        public final int a, b;
        public final Curve curve;

        Segment(int id, int a, int b, Curve curve) {
            this.id = id;
            this.a = a;
            this.b = b;
            this.curve = curve;
        }

        public double length() {
            return curve.length();
        }
    }

    /** A segment travelled in one direction: forward runs from node a to node b. */
    public record DirSeg(int seg, boolean fwd) {
        public DirSeg flip() {
            return new DirSeg(seg, !fwd);
        }
    }

    public record SegmentHit(Segment segment, double s, double distance) {
    }

    private final Map<Integer, Node> nodes = new HashMap<>();
    private final Map<Integer, Segment> segments = new HashMap<>();
    private int nextId = 1;
    /** Bumped on every change to the shape of the railway, so caches know to rebuild. */
    private int revision;

    public Collection<Node> nodes() {
        return nodes.values();
    }

    public Collection<Segment> segments() {
        return segments.values();
    }

    @Nullable
    public Node node(int id) {
        return nodes.get(id);
    }

    @Nullable
    public Segment segment(int id) {
        return segments.get(id);
    }

    public int revision() {
        return revision;
    }

    // ---------------------------------------------------------------- building

    public Node addNode(Vec3 pos, Vec3 axis) {
        Vec3 flat = new Vec3(axis.x, 0, axis.z).normalize();
        Node n = new Node(nextId++, pos, flat);
        nodes.put(n.id, n);
        revision++;
        return n;
    }

    public Segment addSegment(int a, int b, Curve curve) {
        Segment s = new Segment(nextId++, a, b, curve);
        segments.put(s.id, s);
        attach(s);
        revision++;
        return s;
    }

    private void attach(Segment s) {
        Node na = nodes.get(s.a), nb = nodes.get(s.b);
        insertSorted(na.side(sideAt(na, leaveDir(s, na.id))), s.id);
        insertSorted(nb.side(sideAt(nb, leaveDir(s, nb.id))), s.id);
    }

    private static void insertSorted(List<Integer> list, int id) {
        int i = 0;
        while (i < list.size() && list.get(i) < id) i++;
        list.add(i, id);
    }

    public void removeSegment(int id) {
        Segment s = segments.remove(id);
        if (s == null) return;
        for (int nid : new int[]{s.a, s.b}) {
            Node n = nodes.get(nid);
            if (n == null) continue;
            n.plus.remove((Integer) id);
            n.minus.remove((Integer) id);
            if (n.isEmpty()) nodes.remove(nid);
        }
        revision++;
    }

    /** Cuts a segment in two at distance {@code s}, returning the new node between the halves. */
    public Node split(int segId, double s) {
        Segment seg = segments.get(segId);
        Curve[] halves = seg.curve.split(s);
        Vec3 tangent = seg.curve.tangentAt(s);
        Node mid = addNode(halves[0].p3, tangent);
        removeSegmentKeepNodes(seg);
        addSegment(seg.a, mid.id, halves[0]);
        addSegment(mid.id, seg.b, halves[1]);
        return mid;
    }

    private void removeSegmentKeepNodes(Segment s) {
        segments.remove(s.id);
        for (int nid : new int[]{s.a, s.b}) {
            Node n = nodes.get(nid);
            n.plus.remove((Integer) s.id);
            n.minus.remove((Integer) s.id);
        }
    }

    public boolean setSelection(int nodeId, boolean plusSide, int index) {
        Node n = nodes.get(nodeId);
        if (n == null) return false;
        int size = n.side(plusSide).size();
        if (size < 2) return false;
        int v = Math.floorMod(index, size);
        if (plusSide) n.selPlus = v;
        else n.selMinus = v;
        return true;
    }

    // ---------------------------------------------------------------- geometry

    /** The direction a segment leaves the given node in. */
    public Vec3 leaveDir(Segment s, int nodeId) {
        if (s.a == nodeId) return s.curve.tangentAt(0);
        return s.curve.tangentAt(s.curve.length()).reverse();
    }

    public static boolean sideAt(Node n, Vec3 leaveDir) {
        return leaveDir.x * n.axis.x + leaveDir.z * n.axis.z >= 0;
    }

    @Nullable
    public Node nodeNear(Vec3 pos, double radius) {
        Node best = null;
        double bestD = radius * radius;
        for (Node n : nodes.values()) {
            if (Math.abs(n.pos.y - pos.y) > 2.5) continue;
            double d = Curve.flatDistSq(n.pos, pos);
            if (d <= bestD) {
                bestD = d;
                best = n;
            }
        }
        return best;
    }

    @Nullable
    public SegmentHit segmentNear(Vec3 pos, double radius) {
        SegmentHit best = null;
        for (Segment s : segments.values()) {
            Curve c = s.curve;
            double minX = Math.min(Math.min(c.p0.x, c.p1.x), Math.min(c.p2.x, c.p3.x)) - radius;
            double maxX = Math.max(Math.max(c.p0.x, c.p1.x), Math.max(c.p2.x, c.p3.x)) + radius;
            double minZ = Math.min(Math.min(c.p0.z, c.p1.z), Math.min(c.p2.z, c.p3.z)) - radius;
            double maxZ = Math.max(Math.max(c.p0.z, c.p1.z), Math.max(c.p2.z, c.p3.z)) + radius;
            if (pos.x < minX || pos.x > maxX || pos.z < minZ || pos.z > maxZ) continue;
            double at = c.nearest(pos);
            Vec3 p = c.pointAt(at);
            if (Math.abs(p.y - pos.y) > 3) continue;
            double d = Math.sqrt(Curve.flatDistSq(p, pos));
            if (d <= radius && (best == null || d < best.distance)) best = new SegmentHit(s, at, d);
        }
        return best;
    }

    // ---------------------------------------------------------------- travel

    public double length(DirSeg d) {
        Segment s = segments.get(d.seg);
        return s == null ? 0 : s.length();
    }

    public Vec3 point(DirSeg d, double along) {
        Segment s = segments.get(d.seg);
        return s.curve.pointAt(d.fwd ? along : s.length() - along);
    }

    public Vec3 tangent(DirSeg d, double along) {
        Segment s = segments.get(d.seg);
        Vec3 t = s.curve.tangentAt(d.fwd ? along : s.length() - along);
        return d.fwd ? t : t.reverse();
    }

    /** The node a directed segment runs into. */
    public int endNode(DirSeg d) {
        Segment s = segments.get(d.seg);
        return d.fwd ? s.b : s.a;
    }

    public int startNode(DirSeg d) {
        Segment s = segments.get(d.seg);
        return d.fwd ? s.a : s.b;
    }

    /** The segments a train can carry on along after running off the end of {@code d}. */
    public List<Integer> exits(DirSeg d) {
        Segment s = segments.get(d.seg);
        if (s == null) return List.of();
        Node n = nodes.get(endNode(d));
        if (n == null) return List.of();
        Vec3 arriving = tangent(d, s.length());
        return n.side(sideAt(n, arriving));
    }

    /** Where a train goes after the end of {@code d}, following the switch, or null at a dead end. */
    @Nullable
    public DirSeg next(DirSeg d) {
        Segment s = segments.get(d.seg);
        if (s == null) return null;
        Node n = nodes.get(endNode(d));
        if (n == null) return null;
        boolean side = sideAt(n, tangent(d, s.length()));
        List<Integer> out = n.side(side);
        if (out.isEmpty()) return null;
        int id = out.get(n.selection(side));
        if (id == d.seg && out.size() == 1) return null;
        Segment o = segments.get(id);
        return new DirSeg(id, o.a == n.id);
    }

    /** The segment a train backing off the start of {@code d} runs onto, as travelled forwards. */
    @Nullable
    public DirSeg previous(DirSeg d) {
        DirSeg back = next(d.flip());
        return back == null ? null : back.flip();
    }

    /**
     * The branches at a switch, ordered from the one bending furthest left to the one bending furthest
     * right for a train arriving along {@code arriving}.
     */
    public List<Integer> branchesLeftToRight(Node n, boolean side, Vec3 arriving) {
        List<Integer> out = new ArrayList<>(n.side(side));
        Map<Integer, Double> turn = new HashMap<>();
        for (int id : out) {
            Segment s = segments.get(id);
            boolean fwd = s.a == n.id;
            DirSeg d = new DirSeg(id, fwd);
            double probe = Math.min(8, s.length());
            Vec3 p = point(d, probe).subtract(n.pos);
            // Positive cross (y-component of arriving × offset) means the branch bends right.
            double cross = arriving.x * p.z - arriving.z * p.x;
            turn.put(id, cross);
        }
        out.sort((x, y) -> Double.compare(turn.get(x), turn.get(y)));
        return out;
    }

    // ---------------------------------------------------------------- serialisation

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("next", nextId);
        ListTag ns = new ListTag();
        for (Node n : nodes.values()) {
            CompoundTag t = new CompoundTag();
            t.putInt("id", n.id);
            t.putDouble("x", n.pos.x);
            t.putDouble("y", n.pos.y);
            t.putDouble("z", n.pos.z);
            t.putDouble("ax", n.axis.x);
            t.putDouble("az", n.axis.z);
            t.putInt("sp", n.selPlus);
            t.putInt("sm", n.selMinus);
            ns.add(t);
        }
        tag.put("nodes", ns);
        ListTag ss = new ListTag();
        for (Segment s : segments.values()) {
            CompoundTag t = new CompoundTag();
            t.putInt("id", s.id);
            t.putInt("a", s.a);
            t.putInt("b", s.b);
            ListTag pts = new ListTag();
            for (double v : s.curve.toArray()) pts.add(net.minecraft.nbt.DoubleTag.valueOf(v));
            t.put("c", pts);
            ss.add(t);
        }
        tag.put("segments", ss);
        return tag;
    }

    public static TrackGraph load(CompoundTag tag) {
        TrackGraph g = new TrackGraph();
        g.nextId = Math.max(1, tag.getInt("next"));
        for (Tag raw : tag.getList("nodes", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            Node n = new Node(t.getInt("id"), new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z")),
                    new Vec3(t.getDouble("ax"), 0, t.getDouble("az")));
            n.selPlus = t.getInt("sp");
            n.selMinus = t.getInt("sm");
            g.nodes.put(n.id, n);
        }
        for (Tag raw : tag.getList("segments", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            ListTag pts = t.getList("c", Tag.TAG_DOUBLE);
            double[] a = new double[12];
            for (int i = 0; i < 12; i++) a[i] = pts.getDouble(i);
            Segment s = new Segment(t.getInt("id"), t.getInt("a"), t.getInt("b"), Curve.fromArray(a));
            if (!g.nodes.containsKey(s.a) || !g.nodes.containsKey(s.b)) continue;
            g.segments.put(s.id, s);
            g.attach(s);
        }
        g.nodes.values().removeIf(Node::isEmpty);
        return g;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(nodes.size());
        for (Node n : nodes.values()) {
            buf.writeVarInt(n.id);
            buf.writeDouble(n.pos.x);
            buf.writeDouble(n.pos.y);
            buf.writeDouble(n.pos.z);
            buf.writeDouble(n.axis.x);
            buf.writeDouble(n.axis.z);
            buf.writeVarInt(n.selPlus);
            buf.writeVarInt(n.selMinus);
        }
        buf.writeVarInt(segments.size());
        for (Segment s : segments.values()) {
            buf.writeVarInt(s.id);
            buf.writeVarInt(s.a);
            buf.writeVarInt(s.b);
            s.curve.write(buf);
        }
    }

    public static TrackGraph read(FriendlyByteBuf buf) {
        TrackGraph g = new TrackGraph();
        int nn = buf.readVarInt();
        for (int i = 0; i < nn; i++) {
            Node n = new Node(buf.readVarInt(), new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()),
                    new Vec3(buf.readDouble(), 0, buf.readDouble()));
            n.selPlus = buf.readVarInt();
            n.selMinus = buf.readVarInt();
            g.nodes.put(n.id, n);
        }
        int sn = buf.readVarInt();
        for (int i = 0; i < sn; i++) {
            Segment s = new Segment(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), Curve.read(buf));
            g.segments.put(s.id, s);
            g.attach(s);
        }
        return g;
    }
}
