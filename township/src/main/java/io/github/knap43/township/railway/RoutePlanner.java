package io.github.knap43.township.railway;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Surveys a railway between two points: a route across the land that keeps clear of towns, climbs
 * gently, and crosses water only where it must, smoothed into the sweeping curves Iron Horse lays.
 * The survey reads the world's terrain as the world generator shapes it, so it can run away from
 * the server thread and needs no chunks loaded; the builders shape the real ground as they go.
 */
final class RoutePlanner {
    /** Side of a survey cell, in blocks. */
    private static final int CELL = 8;
    /** Length of one stretch of track: one Iron Horse segment, and one piece of the builders' work. */
    static final double PIECE = 32;
    /** Steepest climb the line is graded to, per block. */
    private static final double GRADE = 0.05;
    private static final int MAX_EXPANSIONS = 250_000;
    private static final double HEURISTIC = 1.6;

    /** A place the line must keep out of: a town, by its hall and how far it reaches. */
    record Zone(double x, double z, double radius) {
    }

    record Result(List<Waypoint> waypoints, String problem) {
    }

    private final ChunkGenerator generator;
    private final RandomState random;
    private final LevelHeightAccessor heights;
    private final Map<Long, int[]> columns = new HashMap<>();

    RoutePlanner(ServerLevel level) {
        this.generator = level.getChunkSource().getGenerator();
        this.random = level.getChunkSource().randomState();
        this.heights = LevelHeightAccessor.create(level.getMinBuildHeight(), level.getHeight());
    }

    /** {surface, floor}: the first open block above the land or water, and above the solid ground. */
    private int[] column(int x, int z) {
        return columns.computeIfAbsent(((long) x << 32) | (z & 0xffffffffL), k -> new int[]{
                generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, heights, random),
                generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, random)});
    }

    private boolean wet(int[] c) {
        return c[0] - c[1] >= 2;
    }

    /** Where the track bed would lie here, left to itself: on the ground, or just above the water. */
    private int bed(int x, int z) {
        int[] c = column(x, z);
        return wet(c) ? c[0] + 1 : c[0];
    }

    /**
     * Plans the line from {@code start}, where it leaves its town heading {@code startDir}, to
     * {@code end}. {@code startBed} and {@code endBed} are the real ground heights there.
     */
    Result plan(double sx, double sz, int startBed, double ex, double ez, int endBed, List<Zone> avoid) {
        List<double[]> line = search(sx, sz, ex, ez, avoid);
        if (line == null) return new Result(null, "no_route");
        for (int smoothing = 6; smoothing <= 96; smoothing *= 2) {
            List<double[]> smooth = smooth(resample(line, 2), smoothing);
            List<Waypoint> waypoints = waypoints(smooth, startBed, endBed);
            boolean ok = true;
            for (int i = 0; i + 1 < waypoints.size() && ok; i++) ok = IronHorseLink.valid(waypoints.get(i), waypoints.get(i + 1), 16);
            if (ok) return new Result(waypoints, null);
        }
        return new Result(null, "too_rough");
    }

    // ---- the route across the land -------------------------------------------------------------

    private record Node(int i, int j, double g, double f, Node from) {
    }

    private List<double[]> search(double sx, double sz, double ex, double ez, List<Zone> avoid) {
        double dist = Math.hypot(ex - sx, ez - sz);
        double limit = dist * 1.4 + 160;
        int ti = (int) Math.round((ex - sx) / CELL), tj = (int) Math.round((ez - sz) / CELL);
        PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
        Map<Long, Double> best = new HashMap<>();
        open.add(new Node(0, 0, 0, dist, null));
        best.put(0L, 0.0);
        int expansions = 0;
        while (!open.isEmpty() && expansions++ < MAX_EXPANSIONS) {
            Node n = open.poll();
            if (n.g > best.getOrDefault(key(n.i, n.j), Double.MAX_VALUE)) continue;
            if (n.i == ti && n.j == tj) return path(n, sx, sz, ex, ez);
            double x = sx + n.i * CELL, z = sz + n.j * CELL;
            int here = bed((int) Math.floor(x), (int) Math.floor(z));
            for (int di = -1; di <= 1; di++) {
                for (int dj = -1; dj <= 1; dj++) {
                    if (di == 0 && dj == 0) continue;
                    int ni = n.i + di, nj = n.j + dj;
                    double nx = sx + ni * CELL, nz = sz + nj * CELL;
                    if (Math.hypot(nx - sx, nz - sz) + Math.hypot(nx - ex, nz - ez) > limit) continue;
                    if (blocked(nx, nz, sx, sz, ex, ez, avoid)) continue;
                    double len = (di != 0 && dj != 0 ? Math.sqrt(2) : 1) * CELL;
                    int[] c = column((int) Math.floor(nx), (int) Math.floor(nz));
                    int there = wet(c) ? c[0] + 1 : c[0];
                    double climb = Math.abs(there - here);
                    double cost = len + climb * 3 + Math.max(0, climb - GRADE * 2 * len) * 12;
                    if (wet(c)) cost += len * (c[0] - c[1] > 12 ? 4 : 2);
                    double g = n.g + cost;
                    long k = key(ni, nj);
                    if (g >= best.getOrDefault(k, Double.MAX_VALUE)) continue;
                    best.put(k, g);
                    // Leaning on the distance left finds a good route far sooner than insisting on the very best.
                    open.add(new Node(ni, nj, g, g + HEURISTIC * Math.hypot(nx - ex, nz - ez), n));
                }
            }
        }
        return null;
    }

    /** Inside a town, other than near the two ends, where the line leaves and reaches its towns. */
    private static boolean blocked(double x, double z, double sx, double sz, double ex, double ez, List<Zone> avoid) {
        if (Math.hypot(x - sx, z - sz) < CELL * 2 || Math.hypot(x - ex, z - ez) < CELL * 2) return false;
        for (Zone zone : avoid) if (Math.hypot(x - zone.x, z - zone.z) < zone.radius) return true;
        return false;
    }

    private static long key(int i, int j) {
        return ((long) i << 32) | (j & 0xffffffffL);
    }

    private static List<double[]> path(Node end, double sx, double sz, double ex, double ez) {
        List<double[]> out = new ArrayList<>();
        for (Node n = end; n != null; n = n.from) out.add(0, new double[]{sx + n.i * CELL, sz + n.j * CELL});
        out.set(0, new double[]{sx, sz});
        out.set(out.size() - 1, new double[]{ex, ez});
        return out;
    }

    // ---- smoothing ----------------------------------------------------------------------------

    /** The line as points {@code step} blocks apart. */
    private static List<double[]> resample(List<double[]> line, double step) {
        List<double[]> out = new ArrayList<>();
        out.add(line.get(0));
        double carry = 0;
        for (int i = 0; i + 1 < line.size(); i++) {
            double[] a = line.get(i), b = line.get(i + 1);
            double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
            double s = step - carry;
            while (s <= len) {
                double t = s / len;
                out.add(new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t});
                s += step;
            }
            carry = len - (s - step);
        }
        double[] last = line.get(line.size() - 1), prev = out.get(out.size() - 1);
        if (Math.hypot(last[0] - prev[0], last[1] - prev[1]) > step / 2) out.add(last);
        else out.set(out.size() - 1, last);
        return out;
    }

    /** Rounds off the line's corners: each pass moves every point towards the average of its neighbours. */
    private static List<double[]> smooth(List<double[]> line, int passes) {
        int n = line.size();
        double[][] p = line.toArray(new double[0][]);
        int w = 6;
        for (int pass = 0; pass < passes; pass++) {
            double[][] q = new double[n][];
            for (int i = 0; i < n; i++) {
                if (i == 0 || i == n - 1) {
                    q[i] = p[i];
                    continue;
                }
                // The window narrows towards the ends, which stay where they are.
                int r = Math.min(w, Math.min(i, n - 1 - i));
                double x = 0, z = 0;
                for (int k = i - r; k <= i + r; k++) {
                    x += p[k][0];
                    z += p[k][1];
                }
                q[i] = new double[]{x / (2 * r + 1), z / (2 * r + 1)};
            }
            p = q;
        }
        return resample(List.of(p), 1);
    }

    /** Cuts the smoothed line into stretches, each between two waypoints, and grades its height. */
    private List<Waypoint> waypoints(List<double[]> line, int startBed, int endBed) {
        int n = line.size();
        double[] s = new double[n];
        for (int i = 1; i < n; i++) s[i] = s[i - 1] + Math.hypot(line.get(i)[0] - line.get(i - 1)[0], line.get(i)[1] - line.get(i - 1)[1]);
        double[] target = new double[n], floor = new double[n];
        for (int i = 0; i < n; i++) {
            int x = (int) Math.floor(line.get(i)[0]), z = (int) Math.floor(line.get(i)[1]);
            int[] c = column(x, z);
            target[i] = bed(x, z);
            floor[i] = wet(c) ? c[0] + 1 : Double.NEGATIVE_INFINITY;
        }
        target[0] = startBed;
        target[n - 1] = endBed;
        // Even out the land the line runs over, cutting through rises and banking across hollows...
        double[] y = new double[n];
        int r = 24;
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - r), b = Math.min(n - 1, i + r);
            double sum = 0;
            for (int k = a; k <= b; k++) sum += target[k];
            y[i] = sum / (b - a + 1);
        }
        y[0] = startBed;
        y[n - 1] = endBed;
        // ...keep it to a gentle grade both ways...
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 1; i < n; i++) y[i] = clamp(y[i], y[i - 1] - GRADE * (s[i] - s[i - 1]), y[i - 1] + GRADE * (s[i] - s[i - 1]));
            for (int i = n - 2; i >= 0; i--) y[i] = clamp(y[i], y[i + 1] - GRADE * (s[i + 1] - s[i]), y[i + 1] + GRADE * (s[i + 1] - s[i]));
        }
        // ...and above the water wherever it crosses it, still at that grade.
        for (int i = 0; i < n; i++) y[i] = Math.max(y[i], floor[i]);
        for (int i = 1; i < n; i++) y[i] = Math.max(y[i], y[i - 1] - GRADE * (s[i] - s[i - 1]));
        for (int i = n - 2; i >= 0; i--) y[i] = Math.max(y[i], y[i + 1] - GRADE * (s[i + 1] - s[i]));

        int pieces = Math.max(1, (int) Math.round(s[n - 1] / PIECE));
        List<Waypoint> out = new ArrayList<>();
        int k = 0;
        for (int p = 0; p <= pieces; p++) {
            double want = s[n - 1] * p / pieces;
            while (k < n - 1 && s[k] < want) k++;
            int a = Math.max(0, k - 3), b = Math.min(n - 1, k + 3);
            double dx = line.get(b)[0] - line.get(a)[0], dz = line.get(b)[1] - line.get(a)[1];
            double len = Math.hypot(dx, dz);
            // Whole heights at the ends of each stretch keep its ends on top of a block.
            out.add(new Waypoint(line.get(k)[0], Math.round(y[k]), line.get(k)[1], dx / len, dz / len));
        }
        return out;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
