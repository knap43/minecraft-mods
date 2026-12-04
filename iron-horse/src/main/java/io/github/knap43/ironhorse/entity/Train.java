package io.github.knap43.ironhorse.entity;

import io.github.knap43.ironhorse.track.TrackData;
import io.github.knap43.ironhorse.track.TrackGraph;
import io.github.knap43.ironhorse.track.TrackGraph.DirSeg;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A string of coupled cars on the track, kept by its front car. The train lies along {@code path}, a run of
 * directed segments from behind its rear to beyond its front; {@code front} is how far along the path the
 * front of the first car is. Forward means towards the first car.
 */
public final class Train {
    /** Height of the rail tops above the track bed's ground. */
    public static final double RAIL_TOP = 0.625;
    public static final double MAX_SPEED = 1.0;
    public static final double BRAKE = 0.014;
    public static final double POWER = 0.024;

    public final List<UUID> cars = new ArrayList<>();
    public final List<CarSpec> specs = new ArrayList<>();
    public final List<Boolean> flipped = new ArrayList<>();
    /** Where each car last was, to keep its chunk loaded while waiting for it to load. */
    public final List<Vec3> lastPos = new ArrayList<>();
    public final List<DirSeg> path = new ArrayList<>();
    public double front;
    /** Blocks per tick, positive forwards. */
    public double speed;
    /** The driver's lever: the wanted speed as a share of the top speed, positive forwards. */
    public double throttle;
    public boolean auto;
    public int autoDir = 1;
    public int dwell;
    public boolean reverseAfterDwell;
    @Nullable
    public BlockPos lastStation;
    public double sinceStation;
    public boolean derailed;
    public int waiting;

    public double length() {
        double l = 0;
        for (CarSpec k : specs) l += k.length();
        return l + CarSpec.GAP * Math.max(0, specs.size() - 1);
    }

    /** Distance from the train's front to the front of car {@code i}. */
    public double offset(int i) {
        double o = 0;
        for (int j = 0; j < i; j++) o += specs.get(j).length() + CarSpec.GAP;
        return o;
    }

    public double mass() {
        double m = 0;
        for (CarSpec k : specs) m += k.mass();
        return m;
    }

    public double pathLength(TrackGraph g) {
        double l = 0;
        for (DirSeg d : path) l += g.length(d);
        return l;
    }

    public boolean valid(TrackGraph g) {
        if (path.isEmpty()) return false;
        for (DirSeg d : path) if (g.segment(d.seg()) == null) return false;
        return true;
    }

    // ---------------------------------------------------------------- positions

    public record Place(DirSeg seg, double along, int index) {
    }

    /** The segment and distance along it of a point {@code s} along the path. */
    public Place locate(TrackGraph g, double s) {
        double acc = 0;
        for (int i = 0; i < path.size(); i++) {
            double l = g.length(path.get(i));
            if (s <= acc + l || i == path.size() - 1) {
                return new Place(path.get(i), Math.max(0, Math.min(l, s - acc)), i);
            }
            acc += l;
        }
        return new Place(path.get(0), 0, 0);
    }

    public Vec3 pointAt(TrackGraph g, double s) {
        Place p = locate(g, s);
        return g.point(p.seg, p.along);
    }

    /** A car's position on the rails and its heading, from where its two bogies are. */
    public record Pose(Vec3 pos, float yaw, float pitch, Vec3 forward) {
    }

    public Pose carPose(TrackGraph g, int i) {
        CarSpec k = specs.get(i);
        double carFront = front - offset(i);
        // A car turned round has its own rear bogie towards the front of the train.
        double bf = flipped.get(i) ? k.bogieRear() : k.bogieFront();
        double br = flipped.get(i) ? k.bogieFront() : k.bogieRear();
        double centre = carFront - (bf + k.length() - br) / 2;
        Vec3 pf = pointAt(g, carFront - bf);
        Vec3 pr = pointAt(g, carFront - k.length() + br);
        Vec3 mid = pf.add(pr).scale(0.5).add(0, RAIL_TOP, 0);
        Vec3 fwd = pf.subtract(pr);
        if (fwd.lengthSqr() < 1e-8) fwd = g.tangent(locate(g, centre).seg, locate(g, centre).along);
        fwd = fwd.normalize();
        if (flipped.get(i)) fwd = fwd.reverse();
        float yaw = (float) Math.toDegrees(Math.atan2(-fwd.x, fwd.z));
        float pitch = (float) Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, fwd.y))));
        return new Pose(mid, yaw, pitch, fwd);
    }

    // ---------------------------------------------------------------- path upkeep

    /**
     * Grows the path to cover the whole train and trims what lies beyond it. Returns +1 if the front ran
     * into the end of the track, -1 if the rear did, 0 otherwise.
     */
    public int fit(TrackGraph g) {
        int blocked = 0;
        double len = length();
        for (int pass = 0; pass < 2; pass++) {
            double total = pathLength(g);
            int guard = 0;
            while (front > total && guard++ < 64) {
                DirSeg n = g.next(path.get(path.size() - 1));
                if (n == null) {
                    front = total;
                    blocked = 1;
                    break;
                }
                path.add(n);
                total += g.length(n);
            }
            guard = 0;
            while (front - len < 0 && guard++ < 64) {
                DirSeg p = g.previous(path.get(0));
                if (p == null) {
                    front = Math.min(len, total);
                    blocked = blocked == 0 ? -1 : blocked;
                    break;
                }
                path.add(0, p);
                front += g.length(p);
                total += g.length(p);
            }
            if (front <= pathLength(g) + 1e-6) break;
        }
        while (path.size() > 1 && g.length(path.get(0)) < front - len - 1e-4) {
            front -= g.length(path.get(0));
            path.remove(0);
        }
        double total = pathLength(g);
        while (path.size() > 1 && total - g.length(path.get(path.size() - 1)) > front + 1e-4) {
            total -= g.length(path.get(path.size() - 1));
            path.remove(path.size() - 1);
        }
        return blocked;
    }

    /** Whether the whole train fits on the track it is on. */
    public boolean fits(TrackGraph g) {
        return pathLength(g) >= length() - 1e-3;
    }

    // ---------------------------------------------------------------- looking ahead

    public record Ahead(double station, @Nullable BlockPos stationPos, double end,
                        double switchDist, int switchNode, boolean switchSide, @Nullable Vec3 arriving) {
    }

    /**
     * Walks the track from the middle of the train in direction {@code dir} (+1 forwards), following the
     * switches, up to {@code max} blocks: the distance to the nearest station point, to the end of the
     * line and to the next switch that offers a choice.
     */
    public Ahead lookAhead(TrackGraph g, Map<BlockPos, TrackData.StationPoint> stations, int dir, double max,
                           @Nullable BlockPos skip) {
        double half = length() / 2;
        Place c = locate(g, front - half);
        DirSeg seg = dir > 0 ? c.seg : c.seg.flip();
        double along = dir > 0 ? c.along : g.length(c.seg) - c.along;
        int idx = c.index;
        double travelled = 0;
        double station = Double.POSITIVE_INFINITY, end = Double.POSITIVE_INFINITY, sw = Double.POSITIVE_INFINITY;
        BlockPos stationPos = null;
        int swNode = -1;
        boolean swSide = false;
        Vec3 arriving = null;
        for (int guard = 0; guard < 64 && travelled < max; guard++) {
            double len = g.length(seg);
            for (TrackData.StationPoint sp : stations.values()) {
                if (sp.segment() != seg.seg() || sp.station().equals(skip)) continue;
                double at = seg.fwd() ? sp.s() : len - sp.s();
                if (at + 2.0 < along) continue;
                double d = travelled + at - along;
                if (d < station) {
                    station = d;
                    stationPos = sp.station();
                }
            }
            travelled += len - along;
            // Within the train's own path, follow the path; beyond it, follow the switches.
            DirSeg next = null;
            if (dir > 0 && idx + 1 < path.size()) next = path.get(++idx);
            else if (dir < 0 && idx - 1 >= 0) next = path.get(--idx).flip();
            else {
                idx = dir > 0 ? Integer.MAX_VALUE / 2 : -1;
                List<Integer> exits = g.exits(seg);
                if (exits.size() > 1 && sw == Double.POSITIVE_INFINITY) {
                    sw = travelled;
                    TrackGraph.Node n = g.node(g.endNode(seg));
                    arriving = g.tangent(seg, len);
                    swNode = n.id;
                    swSide = TrackGraph.sideAt(n, arriving);
                }
                next = g.next(seg);
            }
            if (next == null) {
                end = travelled;
                break;
            }
            seg = next;
            along = 0;
        }
        return new Ahead(station, stationPos, end, sw, swNode, swSide, arriving);
    }

    // ---------------------------------------------------------------- splitting and joining

    public Train copyState() {
        Train t = new Train();
        t.path.addAll(path);
        t.front = front;
        t.speed = speed;
        t.throttle = throttle;
        t.auto = auto;
        t.autoDir = autoDir;
        return t;
    }

    /** The cars from {@code from} to {@code to} (exclusive) as a train of their own, standing where they are. */
    public Train slice(int from, int to) {
        Train t = copyState();
        t.front = front - offset(from);
        for (int i = from; i < to; i++) {
            t.cars.add(cars.get(i));
            t.specs.add(specs.get(i));
            t.flipped.add(flipped.get(i));
            t.lastPos.add(lastPos.get(i));
        }
        if (from > 0) {
            t.speed = 0;
            t.throttle = 0;
            t.auto = false;
        }
        return t;
    }

    /** This train turned end for end: the last car becomes the first. */
    public Train reversed(TrackGraph g) {
        Train t = new Train();
        double total = pathLength(g);
        for (int i = path.size() - 1; i >= 0; i--) t.path.add(path.get(i).flip());
        t.front = total - (front - length());
        for (int i = cars.size() - 1; i >= 0; i--) {
            t.cars.add(cars.get(i));
            t.specs.add(specs.get(i));
            t.flipped.add(!flipped.get(i));
            t.lastPos.add(lastPos.get(i));
        }
        t.speed = -speed;
        t.throttle = -throttle;
        t.auto = auto;
        t.autoDir = -autoDir;
        return t;
    }

    /**
     * Joins {@code back} on behind {@code ahead}, both facing the same way, with the front of {@code back}
     * near the rear of {@code ahead}. Returns null if their tracks do not join up.
     */
    @Nullable
    public static Train couple(TrackGraph g, Train ahead, Train back) {
        DirSeg first = ahead.path.get(0);
        List<DirSeg> joined = null;
        double before = 0;
        for (int i = 0; i < back.path.size(); i++) {
            if (back.path.get(i).equals(first)) {
                joined = new ArrayList<>(back.path.subList(0, i));
                break;
            }
        }
        if (joined == null) {
            DirSeg last = back.path.get(back.path.size() - 1);
            DirSeg after = g.next(last);
            if (after == null || !after.equals(first)) {
                // The two might meet across a switch set the other way: accept any exit of the node.
                if (g.segment(last.seg()) == null || g.endNode(last) != g.startNode(first)) return null;
                if (!g.exits(last).contains(first.seg())) return null;
            }
            joined = new ArrayList<>(back.path);
        }
        for (DirSeg d : joined) before += g.length(d);
        joined.addAll(ahead.path);
        Train t = ahead.copyState();
        t.path.clear();
        t.path.addAll(joined);
        t.front = before + ahead.front;
        t.speed = 0;
        for (Train part : new Train[]{ahead, back}) {
            t.cars.addAll(part.cars);
            t.specs.addAll(part.specs);
            t.flipped.addAll(part.flipped);
            t.lastPos.addAll(part.lastPos);
        }
        return t;
    }

    public Vec3 frontPoint(TrackGraph g) {
        return pointAt(g, front);
    }

    public Vec3 rearPoint(TrackGraph g) {
        return pointAt(g, front - length());
    }

    /** Joins two trains whose ends are close, whichever ends those are; null if they cannot be joined. */
    @Nullable
    public static Train join(TrackGraph g, Train a, Train b, double reach) {
        Vec3 af = a.frontPoint(g), ar = a.rearPoint(g), bf = b.frontPoint(g), br = b.rearPoint(g);
        double r2 = reach * reach;
        if (ar.distanceToSqr(bf) <= r2) return couple(g, a, b);
        if (af.distanceToSqr(br) <= r2) return couple(g, b, a);
        if (af.distanceToSqr(bf) <= r2) return couple(g, a.reversed(g), b);
        if (ar.distanceToSqr(br) <= r2) return couple(g, a, b.reversed(g));
        return null;
    }

    // ---------------------------------------------------------------- saving

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag cs = new ListTag();
        for (int i = 0; i < cars.size(); i++) {
            CompoundTag c = new CompoundTag();
            c.putUUID("id", cars.get(i));
            c.put("spec", specs.get(i).save());
            c.putBoolean("flipped", flipped.get(i));
            Vec3 p = lastPos.get(i);
            c.putDouble("x", p.x);
            c.putDouble("y", p.y);
            c.putDouble("z", p.z);
            cs.add(c);
        }
        tag.put("cars", cs);
        ListTag ps = new ListTag();
        for (DirSeg d : path) {
            CompoundTag c = new CompoundTag();
            c.putInt("seg", d.seg());
            c.putBoolean("fwd", d.fwd());
            ps.add(c);
        }
        tag.put("path", ps);
        tag.putDouble("front", front);
        tag.putDouble("speed", speed);
        tag.putDouble("throttle", throttle);
        tag.putBoolean("auto", auto);
        tag.putInt("autoDir", autoDir);
        tag.putInt("dwell", dwell);
        tag.putBoolean("reverseAfterDwell", reverseAfterDwell);
        if (lastStation != null) tag.put("lastStation", NbtUtils.writeBlockPos(lastStation));
        tag.putDouble("sinceStation", sinceStation);
        tag.putBoolean("derailed", derailed);
        return tag;
    }

    public static Train load(CompoundTag tag) {
        Train t = new Train();
        for (Tag raw : tag.getList("cars", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) raw;
            t.cars.add(c.getUUID("id"));
            t.specs.add(CarSpec.load(c.getCompound("spec")));
            t.flipped.add(c.getBoolean("flipped"));
            t.lastPos.add(new Vec3(c.getDouble("x"), c.getDouble("y"), c.getDouble("z")));
        }
        for (Tag raw : tag.getList("path", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) raw;
            t.path.add(new DirSeg(c.getInt("seg"), c.getBoolean("fwd")));
        }
        t.front = tag.getDouble("front");
        t.speed = tag.getDouble("speed");
        t.throttle = tag.getDouble("throttle");
        t.auto = tag.getBoolean("auto");
        t.autoDir = tag.getInt("autoDir") == 0 ? 1 : tag.getInt("autoDir");
        t.dwell = tag.getInt("dwell");
        t.reverseAfterDwell = tag.getBoolean("reverseAfterDwell");
        t.lastStation = NbtUtils.readBlockPos(tag, "lastStation").orElse(null);
        t.sinceStation = tag.getDouble("sinceStation");
        t.derailed = tag.getBoolean("derailed");
        return t;
    }
}
