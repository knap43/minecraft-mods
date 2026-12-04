package io.github.knap43.ironhorse.track;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Works out the track the Track Layer will build between two clicks. Used on the server to build it and
 * on the client to preview it, so the preview is exactly what you get.
 */
public final class TrackPlanner {
    /** How close to existing track a click has to be to join it. */
    public static final double NODE_SNAP = 2.5;
    public static final double SEGMENT_SNAP = 2.2;
    public static final double MIN_RADIUS = 9;
    public static final double MAX_LENGTH = 128;
    public static final double MAX_GRADE = 0.3;
    public static final double MIN_LENGTH = 3;
    /** Blocks of track one Railway Track item lays. */
    public static final double BLOCKS_PER_ITEM = 2;

    private TrackPlanner() {
    }

    public enum Kind { FREE, NODE, SEGMENT }

    /** One end of a planned track: a point, the direction the track runs there, and what it joins. */
    public record Anchor(Vec3 pos, Vec3 dir, Kind kind, int id, double s) {
    }

    public record Plan(Anchor start, Anchor end, @Nullable Curve curve, @Nullable Component error) {
        public boolean ok() {
            return error == null && curve != null;
        }

        public int cost() {
            return curve == null ? 0 : (int) Math.ceil(curve.length() / BLOCKS_PER_ITEM);
        }
    }

    public static Vec3 groundPoint(BlockPos clicked) {
        return new Vec3(clicked.getX() + 0.5, clicked.getY() + 1, clicked.getZ() + 0.5);
    }

    /** Snaps a horizontal direction to the nearest of the eight compass and diagonal directions. */
    public static Vec3 snap8(Vec3 dir) {
        double angle = Math.atan2(dir.z, dir.x);
        double step = Math.PI / 4;
        double a = Math.round(angle / step) * step;
        return new Vec3(Math.cos(a), 0, Math.sin(a));
    }

    private static Vec3 flat(Vec3 v) {
        Vec3 f = new Vec3(v.x, 0, v.z);
        return f.lengthSqr() < 1e-9 ? new Vec3(1, 0, 0) : f.normalize();
    }

    /**
     * The point a click lands on: a node of existing track if close to one, a point on existing track if
     * close to it, or the top of the clicked block. {@code facing} picks which way an existing track's
     * direction is taken.
     */
    public static Anchor anchorAt(TrackGraph g, BlockPos clicked, Vec3 hit, Vec3 facing) {
        Vec3 ground = groundPoint(clicked);
        Vec3 probe = new Vec3(hit.x, ground.y, hit.z);
        TrackGraph.Node node = g.nodeNear(probe, NODE_SNAP);
        if (node != null) {
            Vec3 dir = facing.dot(node.axis) >= 0 ? node.axis : node.axis.reverse();
            return new Anchor(node.pos, dir, Kind.NODE, node.id, 0);
        }
        TrackGraph.SegmentHit sh = g.segmentNear(probe, SEGMENT_SNAP);
        if (sh != null) {
            Curve c = sh.segment().curve;
            // Near either end of the segment, join its node instead of cutting a sliver off.
            if (sh.s() < 3 || sh.s() > c.length() - 3) {
                TrackGraph.Node end = g.node(sh.s() < 3 ? sh.segment().a : sh.segment().b);
                if (end != null) {
                    Vec3 dir = facing.dot(end.axis) >= 0 ? end.axis : end.axis.reverse();
                    return new Anchor(end.pos, dir, Kind.NODE, end.id, 0);
                }
            }
            Vec3 t = flat(c.tangentAt(sh.s()));
            Vec3 dir = facing.dot(t) >= 0 ? t : t.reverse();
            return new Anchor(c.pointAt(sh.s()), dir, Kind.SEGMENT, sh.segment().id, sh.s());
        }
        return new Anchor(ground, snap8(flat(facing)), Kind.FREE, -1, 0);
    }

    /** Re-finds a start remembered by the Track Layer, in case the railway changed since. */
    public static Anchor resolveStart(TrackGraph g, Vec3 pos, Vec3 dir) {
        TrackGraph.Node node = g.nodeNear(pos, 0.75);
        if (node != null) {
            Vec3 d = dir.dot(node.axis) >= 0 ? node.axis : node.axis.reverse();
            return new Anchor(node.pos, d, Kind.NODE, node.id, 0);
        }
        TrackGraph.SegmentHit sh = g.segmentNear(pos, 0.75);
        if (sh != null) {
            Vec3 t = flat(sh.segment().curve.tangentAt(sh.s()));
            Vec3 d = dir.dot(t) >= 0 ? t : t.reverse();
            return new Anchor(sh.segment().curve.pointAt(sh.s()), d, Kind.SEGMENT, sh.segment().id, sh.s());
        }
        return new Anchor(pos, flat(dir), Kind.FREE, -1, 0);
    }

    public static Plan plan(TrackGraph g, Anchor start, BlockPos clicked, Vec3 hit) {
        Vec3 ground = groundPoint(clicked);
        Vec3 chordGuess = flat(new Vec3(hit.x - start.pos.x, 0, hit.z - start.pos.z));
        Anchor end = anchorAt(g, clicked, hit, chordGuess);
        Vec3 chord = new Vec3(end.pos.x - start.pos.x, 0, end.pos.z - start.pos.z);
        double dist = chord.length();
        if (end.kind == Kind.FREE) end = new Anchor(ground, end.dir, Kind.FREE, -1, 0);
        if (dist < MIN_LENGTH) return new Plan(start, end, null, Component.translatable("message.ironhorse.too_short"));
        if (start.kind != Kind.FREE && start.kind == end.kind && start.id == end.id)
            return new Plan(start, end, null, Component.translatable("message.ironhorse.same_track"));
        Vec3 c = chord.scale(1 / dist);
        if (start.dir.dot(c) <= 0.05)
            return new Plan(start, end, null, Component.translatable("message.ironhorse.behind"));

        Vec3 endDir;
        if (end.kind == Kind.FREE) {
            // The tangent a circular arc from the start would arrive with, rounded to a compass direction.
            double k = 2 * start.dir.dot(c);
            Vec3 arc = new Vec3(c.x * k - start.dir.x, 0, c.z * k - start.dir.z);
            endDir = snap8(arc);
        } else {
            endDir = end.dir.dot(c) >= 0 ? end.dir : end.dir.reverse();
        }
        end = new Anchor(end.pos, endDir, end.kind, end.id, end.s);
        if (endDir.dot(c) <= 0.05)
            return new Plan(start, end, null, Component.translatable("message.ironhorse.too_sharp"));

        Curve curve = Curve.between(start.pos, start.dir, end.pos, endDir);
        double turn = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, start.dir.dot(endDir)))));
        if (turn > 91) return new Plan(start, end, curve, Component.translatable("message.ironhorse.too_sharp"));
        if (curve.length() > MAX_LENGTH)
            return new Plan(start, end, curve, Component.translatable("message.ironhorse.too_long", (int) MAX_LENGTH));
        double r = curve.minRadius();
        if (r < MIN_RADIUS)
            return new Plan(start, end, curve, Component.translatable("message.ironhorse.too_tight", (int) r, (int) MIN_RADIUS));
        if (curve.maxGrade() > MAX_GRADE)
            return new Plan(start, end, curve, Component.translatable("message.ironhorse.too_steep"));
        return new Plan(start, end, curve, null);
    }
}
