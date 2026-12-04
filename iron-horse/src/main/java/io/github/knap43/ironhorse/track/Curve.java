package io.github.knap43.ironhorse.track;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

/**
 * A cubic Bézier between two track nodes, measured by arc length so that trains can move along it
 * at an even speed. Points are on the track bed's surface (the ground the ballast sits on), centred
 * between the rails.
 */
public final class Curve {
    public final Vec3 p0, p1, p2, p3;
    private final double[] ts;
    private final double[] lens;
    private final double length;

    public Curve(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3) {
        this.p0 = p0;
        this.p1 = p1;
        this.p2 = p2;
        this.p3 = p3;
        double rough = p0.distanceTo(p1) + p1.distanceTo(p2) + p2.distanceTo(p3);
        int n = Math.max(16, (int) Math.ceil(rough * 4));
        ts = new double[n + 1];
        lens = new double[n + 1];
        Vec3 prev = p0;
        double acc = 0;
        for (int i = 1; i <= n; i++) {
            double t = (double) i / n;
            Vec3 p = at(t);
            acc += p.distanceTo(prev);
            prev = p;
            ts[i] = t;
            lens[i] = acc;
        }
        length = acc;
    }

    /** A curve leaving {@code a} along {@code dirA} and arriving at {@code b} travelling along {@code dirB}. */
    public static Curve between(Vec3 a, Vec3 dirA, Vec3 b, Vec3 dirB) {
        double flat = Math.sqrt((b.x - a.x) * (b.x - a.x) + (b.z - a.z) * (b.z - a.z));
        double cos = Math.max(-1, Math.min(1, dirA.x * dirB.x + dirA.z * dirB.z));
        // Handle lengths that keep a single bend close to a circular arc, and a straight line straight.
        double angle = Math.acos(cos);
        double k = angle < 1e-3 ? flat / 3 : flat * (4.0 / 3.0) * Math.tan(angle / 4) / (2 * Math.sin(angle / 2));
        k = Math.max(k, flat * 0.25);
        Vec3 c1 = a.add(dirA.x * k, 0, dirA.z * k);
        Vec3 c2 = b.subtract(dirB.x * k, 0, dirB.z * k);
        return new Curve(a, c1, c2, b);
    }

    public double length() {
        return length;
    }

    public Vec3 at(double t) {
        double u = 1 - t;
        double a = u * u * u, b = 3 * u * u * t, c = 3 * u * t * t, d = t * t * t;
        return new Vec3(a * p0.x + b * p1.x + c * p2.x + d * p3.x,
                a * p0.y + b * p1.y + c * p2.y + d * p3.y,
                a * p0.z + b * p1.z + c * p2.z + d * p3.z);
    }

    public Vec3 derivative(double t) {
        double u = 1 - t;
        double a = 3 * u * u, b = 6 * u * t, c = 3 * t * t;
        return new Vec3(a * (p1.x - p0.x) + b * (p2.x - p1.x) + c * (p3.x - p2.x),
                a * (p1.y - p0.y) + b * (p2.y - p1.y) + c * (p3.y - p2.y),
                a * (p1.z - p0.z) + b * (p2.z - p1.z) + c * (p3.z - p2.z));
    }

    /** The Bézier parameter at distance {@code s} along the curve. */
    public double tAt(double s) {
        if (s <= 0) return 0;
        if (s >= length) return 1;
        int lo = 0, hi = lens.length - 1;
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (lens[mid] < s) lo = mid;
            else hi = mid;
        }
        double span = lens[hi] - lens[lo];
        double f = span <= 0 ? 0 : (s - lens[lo]) / span;
        return ts[lo] + (ts[hi] - ts[lo]) * f;
    }

    public double distanceAtT(double t) {
        if (t <= 0) return 0;
        if (t >= 1) return length;
        double fi = t * (ts.length - 1);
        int i = (int) fi;
        return lens[i] + (lens[Math.min(i + 1, lens.length - 1)] - lens[i]) * (fi - i);
    }

    public Vec3 pointAt(double s) {
        return at(tAt(s));
    }

    /** Unit tangent at distance {@code s}, pointing from the start towards the end. */
    public Vec3 tangentAt(double s) {
        Vec3 d = derivative(tAt(s));
        double l = d.length();
        if (l < 1e-9) return p3.subtract(p0).normalize();
        return d.scale(1 / l);
    }

    /** The distance along the curve of the point nearest {@code pos}, measured horizontally. */
    public double nearest(Vec3 pos) {
        double best = 0, bestD = Double.MAX_VALUE;
        int n = Math.max(8, (int) Math.ceil(length * 2));
        for (int i = 0; i <= n; i++) {
            double s = length * i / n;
            double d = flatDistSq(pointAt(s), pos);
            if (d < bestD) {
                bestD = d;
                best = s;
            }
        }
        double step = length / n;
        for (int iter = 0; iter < 12; iter++) {
            step *= 0.5;
            for (double s : new double[]{best - step, best + step}) {
                if (s < 0 || s > length) continue;
                double d = flatDistSq(pointAt(s), pos);
                if (d < bestD) {
                    bestD = d;
                    best = s;
                }
            }
        }
        return best;
    }

    public static double flatDistSq(Vec3 a, Vec3 b) {
        double dx = a.x - b.x, dz = a.z - b.z;
        return dx * dx + dz * dz;
    }

    /** The two halves of this curve, cut at distance {@code s}. */
    public Curve[] split(double s) {
        double t = tAt(s);
        Vec3 a = p0.lerp(p1, t), b = p1.lerp(p2, t), c = p2.lerp(p3, t);
        Vec3 d = a.lerp(b, t), e = b.lerp(c, t);
        Vec3 f = d.lerp(e, t);
        return new Curve[]{new Curve(p0, a, d, f), new Curve(f, e, c, p3)};
    }

    public Curve reversed() {
        return new Curve(p3, p2, p1, p0);
    }

    /** The tightest horizontal radius of this curve, sampled. Straight curves give infinity. */
    public double minRadius() {
        double min = Double.POSITIVE_INFINITY;
        int n = Math.max(8, (int) Math.ceil(length));
        for (int i = 0; i <= n; i++) {
            double t = (double) i / n;
            Vec3 d1 = derivative(t);
            double u = 1 - t;
            Vec3 d2 = p2.subtract(p1.scale(2)).add(p0).scale(6 * u).add(p3.subtract(p2.scale(2)).add(p1).scale(6 * t));
            double speed = Math.sqrt(d1.x * d1.x + d1.z * d1.z);
            double cross = Math.abs(d1.x * d2.z - d1.z * d2.x);
            if (cross < 1e-9 || speed < 1e-9) continue;
            min = Math.min(min, speed * speed * speed / cross);
        }
        return min;
    }

    /** Steepest rise per block along the curve, sampled. */
    public double maxGrade() {
        double max = 0;
        int n = Math.max(8, (int) Math.ceil(length));
        for (int i = 0; i <= n; i++) {
            Vec3 d = derivative((double) i / n);
            double flat = Math.sqrt(d.x * d.x + d.z * d.z);
            if (flat > 1e-9) max = Math.max(max, Math.abs(d.y) / flat);
        }
        return max;
    }

    public void write(FriendlyByteBuf buf) {
        for (Vec3 p : new Vec3[]{p0, p1, p2, p3}) {
            buf.writeDouble(p.x);
            buf.writeDouble(p.y);
            buf.writeDouble(p.z);
        }
    }

    public static Curve read(FriendlyByteBuf buf) {
        Vec3[] p = new Vec3[4];
        for (int i = 0; i < 4; i++) p[i] = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        return new Curve(p[0], p[1], p[2], p[3]);
    }

    public double[] toArray() {
        return new double[]{p0.x, p0.y, p0.z, p1.x, p1.y, p1.z, p2.x, p2.y, p2.z, p3.x, p3.y, p3.z};
    }

    public static Curve fromArray(double[] a) {
        return new Curve(new Vec3(a[0], a[1], a[2]), new Vec3(a[3], a[4], a[5]),
                new Vec3(a[6], a[7], a[8]), new Vec3(a[9], a[10], a[11]));
    }
}
