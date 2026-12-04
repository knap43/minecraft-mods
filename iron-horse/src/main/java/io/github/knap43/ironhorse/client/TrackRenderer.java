package io.github.knap43.ironhorse.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.knap43.ironhorse.track.Curve;
import io.github.knap43.ironhorse.track.TrackGraph;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Draws the railway: a gravel bed, timber sleepers and two steel rails along every segment, and buffer stops. */
public final class TrackRenderer {
    public static final double GAUGE = 1.0;
    private static final RenderType TYPE = RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS);

    /** Quads of one segment (or one buffer stop), in coordinates relative to {@code origin}. */
    private static final class Mesh {
        final Vec3 origin;
        final AABB box;
        final float[] data;
        final int vertices;
        final long builtAt;
        /** The curve this mesh was built from, so a segment that changed shape is rebuilt. */
        double[] shape;

        Mesh(Vec3 origin, AABB box, float[] data, int vertices, long builtAt) {
            this.origin = origin;
            this.box = box;
            this.data = data;
            this.vertices = vertices;
            this.builtAt = builtAt;
        }
    }

    private static final int STRIDE = 12;
    private static final Map<Integer, Mesh> SEGMENTS = new HashMap<>();
    private static final Map<Integer, Mesh> BUFFERS = new HashMap<>();
    private static TrackGraph lastGraph;
    private static int lastRevision = -1;

    private TrackRenderer() {
    }

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        TrackGraph g = ClientTracks.current();
        if (g != lastGraph || g.revision() != lastRevision) {
            // Segments never change shape under the same id within a railway, but a new copy from the server
            // or another dimension may reuse ids: keep what still matches, drop the rest.
            lastGraph = g;
            lastRevision = g.revision();
            SEGMENTS.keySet().removeIf(id -> g.segment(id) == null);
            BUFFERS.clear();
        }
        if (g.segments().isEmpty()) return;
        Vec3 cam = event.getCamera().getPosition();
        double reach = mc.options.getEffectiveRenderDistance() * 16.0 + 16;
        long now = level.getGameTime();
        int budget = 6;

        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buffers.getBuffer(TYPE);
        PoseStack pose = event.getPoseStack();
        for (TrackGraph.Segment s : g.segments()) {
            AABB box = bounds(s.curve);
            if (box.distanceToSqr(cam) > reach * reach || !event.getFrustum().isVisible(box)) continue;
            Mesh m = SEGMENTS.get(s.id);
            double[] shape = s.curve.toArray();
            if (m != null && !Arrays.equals(m.shape, shape)) {
                SEGMENTS.remove(s.id);
                m = null;
            }
            if ((m == null && budget > 0) || (m != null && now - m.builtAt > 100 && budget > 3)) {
                budget--;
                m = buildSegment(level, s.curve, now);
                m.shape = shape;
                SEGMENTS.put(s.id, m);
            }
            if (m != null) draw(pose, vc, m, cam);
        }
        for (TrackGraph.Node n : g.nodes()) {
            if (n.side(true).isEmpty() == n.side(false).isEmpty()) continue;
            Mesh m = BUFFERS.get(n.id);
            if (m == null || now - m.builtAt > 100) {
                m = buildBuffer(level, n);
                BUFFERS.put(n.id, m);
            }
            if (m.box.distanceToSqr(cam) > reach * reach || !event.getFrustum().isVisible(m.box)) continue;
            draw(pose, vc, m, cam);
        }
        buffers.endBatch(TYPE);
    }

    private static AABB bounds(Curve c) {
        double minX = Math.min(Math.min(c.p0.x, c.p1.x), Math.min(c.p2.x, c.p3.x));
        double minY = Math.min(Math.min(c.p0.y, c.p1.y), Math.min(c.p2.y, c.p3.y));
        double minZ = Math.min(Math.min(c.p0.z, c.p1.z), Math.min(c.p2.z, c.p3.z));
        double maxX = Math.max(Math.max(c.p0.x, c.p1.x), Math.max(c.p2.x, c.p3.x));
        double maxY = Math.max(Math.max(c.p0.y, c.p1.y), Math.max(c.p2.y, c.p3.y));
        double maxZ = Math.max(Math.max(c.p0.z, c.p1.z), Math.max(c.p2.z, c.p3.z));
        return new AABB(minX - 3, minY - 1, minZ - 3, maxX + 3, maxY + 2, maxZ + 3);
    }

    private static void draw(PoseStack pose, VertexConsumer vc, Mesh m, Vec3 cam) {
        pose.pushPose();
        pose.translate(m.origin.x - cam.x, m.origin.y - cam.y, m.origin.z - cam.z);
        PoseStack.Pose last = pose.last();
        float[] d = m.data;
        for (int i = 0; i < m.vertices; i++) {
            int o = i * STRIDE;
            vc.addVertex(last, d[o], d[o + 1], d[o + 2])
                    .setColor(d[o + 5], d[o + 6], d[o + 7], 1F)
                    .setUv(d[o + 3], d[o + 4])
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(Float.floatToRawIntBits(d[o + 11]))
                    .setNormal(last, d[o + 8], d[o + 9], d[o + 10]);
        }
        pose.popPose();
    }

    // ---------------------------------------------------------------- building

    /** Collects quads relative to an origin. */
    private static final class Builder {
        final Vec3 origin;
        final List<float[]> verts = new ArrayList<>();
        TextureAtlasSprite sprite;
        float r = 1, g = 1, b = 1;
        int light;

        Builder(Vec3 origin) {
            this.origin = origin;
        }

        Builder tex(String block, int rgb) {
            sprite = Kit.sprite(block);
            r = ((rgb >> 16) & 0xFF) / 255F;
            g = ((rgb >> 8) & 0xFF) / 255F;
            b = (rgb & 0xFF) / 255F;
            return this;
        }

        /** A quad through four world points, wound to face {@code n}, with texture fractions per corner. */
        void quad(Vec3 a, Vec3 bb, Vec3 c, Vec3 d, Vec3 n, float shade, float u0, float v0, float u1, float v1) {
            Vec3[] p = {a, bb, c, d};
            float[][] uv = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
            Vec3 cross = bb.subtract(a).cross(c.subtract(a));
            boolean flip = cross.dot(n) < 0;
            for (int k = 0; k < 4; k++) {
                int i = flip ? 3 - k : k;
                Vec3 q = p[i].subtract(origin);
                verts.add(new float[]{(float) q.x, (float) q.y, (float) q.z,
                        sprite.getU(uv[i][0]), sprite.getV(uv[i][1]),
                        r * shade, g * shade, b * shade,
                        (float) n.x, (float) n.y, (float) n.z, Float.intBitsToFloat(light)});
            }
        }

        /** A box given by its centre, three unit axes (across, up, along) and half sizes. */
        void box(Vec3 c, Vec3 ax, Vec3 up, Vec3 al, double hx, double hy, double hz, boolean bottom) {
            for (int s = -1; s <= 1; s += 2) {
                if (s < 0 && !bottom) continue;
                Vec3 f = c.add(up.scale(s * hy));
                quad(f.add(ax.scale(-hx)).add(al.scale(-hz)), f.add(ax.scale(hx)).add(al.scale(-hz)),
                        f.add(ax.scale(hx)).add(al.scale(hz)), f.add(ax.scale(-hx)).add(al.scale(hz)),
                        up.scale(s), s > 0 ? 1F : 0.5F, 0, 0, (float) Math.min(1, hx * 2), (float) Math.min(1, hz * 2));
            }
            for (int s = -1; s <= 1; s += 2) {
                Vec3 f = c.add(ax.scale(s * hx));
                quad(f.add(al.scale(-hz)).add(up.scale(-hy)), f.add(al.scale(hz)).add(up.scale(-hy)),
                        f.add(al.scale(hz)).add(up.scale(hy)), f.add(al.scale(-hz)).add(up.scale(hy)),
                        ax.scale(s), 0.8F, 0, 0, (float) Math.min(1, hz * 2), (float) Math.min(1, hy * 2));
                Vec3 e = c.add(al.scale(s * hz));
                quad(e.add(ax.scale(-hx)).add(up.scale(-hy)), e.add(ax.scale(hx)).add(up.scale(-hy)),
                        e.add(ax.scale(hx)).add(up.scale(hy)), e.add(ax.scale(-hx)).add(up.scale(hy)),
                        al.scale(s), 0.9F, 0, 0, (float) Math.min(1, hx * 2), (float) Math.min(1, hy * 2));
            }
        }

        Mesh build(AABB box, long now) {
            float[] data = new float[verts.size() * STRIDE];
            for (int i = 0; i < verts.size(); i++) System.arraycopy(verts.get(i), 0, data, i * STRIDE, STRIDE);
            return new Mesh(origin, box, data, verts.size(), now);
        }
    }

    private record Frame(Vec3 p, Vec3 along, Vec3 right, Vec3 up) {
        Vec3 at(double across, double height) {
            return p.add(right.scale(across)).add(up.scale(height));
        }
    }

    private static Frame frame(Curve c, double s) {
        Vec3 p = c.pointAt(s);
        Vec3 t = c.tangentAt(s);
        Vec3 right = new Vec3(-t.z, 0, t.x);
        right = right.lengthSqr() < 1e-9 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(t).normalize();
        if (up.y < 0) up = up.reverse();
        return new Frame(p, t, right, up);
    }

    private static int lightAt(ClientLevel level, Vec3 p) {
        return LevelRenderer.getLightColor(level, BlockPos.containing(p.x, p.y + 0.5, p.z));
    }

    private static Mesh buildSegment(ClientLevel level, Curve c, long now) {
        Builder b = new Builder(c.p0);
        double len = c.length();
        int pieces = Math.max(1, (int) Math.ceil(len / 0.5));
        Frame[] f = new Frame[pieces + 1];
        int[] lights = new int[pieces + 1];
        for (int i = 0; i <= pieces; i++) {
            f[i] = frame(c, len * i / pieces);
            lights[i] = lightAt(level, f[i].p);
        }
        // Gravel bed: a flat top four blocks wide with sloping shoulders.
        b.tex("gravel", 0xB8B0A8);
        for (int i = 0; i < pieces; i++) {
            Frame a = f[i], z = f[i + 1];
            b.light = lights[i];
            float v0 = (i % 2) * 0.5F, v1 = v0 + 0.5F;
            for (int col = -2; col < 2; col++) {
                b.quad(a.at(col, 0.2), a.at(col + 1, 0.2), z.at(col + 1, 0.2), z.at(col, 0.2), a.up, 1F, 0, v0, 1, v1);
            }
            for (int s = -1; s <= 1; s += 2) {
                Vec3 n = a.up.scale(0.9).add(a.right.scale(s * 0.45)).normalize();
                b.quad(a.at(s * 2.0, 0.2), a.at(s * 2.45, -0.05), z.at(s * 2.45, -0.05), z.at(s * 2.0, 0.2), n, 0.85F, 0, v0, 0.45F, v1);
            }
        }
        // Sleepers.
        b.tex("spruce_planks", 0x8C6E50);
        for (double s = 0.4; s < len; s += 0.8) {
            Frame fr = frame(c, s);
            b.light = lights[Math.min(pieces, (int) Math.round(s / len * pieces))];
            b.box(fr.at(0, 0.29), fr.right, fr.up, fr.along, 1.75, 0.09, 0.22, false);
        }
        // Rails: a polished top and darker sides.
        b.tex("iron_block", 0xD8D8DC);
        for (int i = 0; i < pieces; i++) {
            Frame a = f[i], z = f[i + 1];
            b.light = lights[i];
            float v0 = (i % 2) * 0.5F, v1 = v0 + 0.5F;
            for (int side = -1; side <= 1; side += 2) {
                double x = side * GAUGE;
                b.quad(a.at(x - 0.09, 0.625), a.at(x + 0.09, 0.625), z.at(x + 0.09, 0.625), z.at(x - 0.09, 0.625), a.up, 1F, 0, v0, 0.18F, v1);
                for (int e = -1; e <= 1; e += 2) {
                    double ex = x + e * 0.09;
                    b.quad(a.at(ex, 0.38), a.at(ex, 0.625), z.at(ex, 0.625), z.at(ex, 0.38), a.right.scale(e), 0.6F, 0, v0, 0.25F, v1);
                }
                // Rail foot.
                b.quad(a.at(x - 0.16, 0.42), a.at(x + 0.16, 0.42), z.at(x + 0.16, 0.42), z.at(x - 0.16, 0.42), a.up, 0.55F, 0, v0, 0.3F, v1);
            }
        }
        return b.build(bounds(c), now);
    }

    private static Mesh buildBuffer(ClientLevel level, TrackGraph.Node n) {
        Vec3 out = n.side(true).isEmpty() ? n.axis : n.axis.reverse();
        Vec3 right = new Vec3(-out.z, 0, out.x);
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 base = n.pos.add(out.scale(0.6));
        Builder b = new Builder(n.pos);
        b.light = lightAt(level, base);
        b.tex("red_concrete", 0xFFFFFF);
        b.box(base.add(0, 0.95, 0), right, up, out, 1.7, 0.35, 0.25, true);
        b.tex("white_concrete", 0xFFFFFF);
        for (int s = -1; s <= 1; s += 2) b.box(base.add(right.scale(s * 0.55)).add(0, 0.95, -0.0).add(out.scale(-0.01)), right, up, out, 0.25, 0.36, 0.26, false);
        b.tex("black_concrete", 0x444444);
        for (int s = -1; s <= 1; s += 2) {
            b.box(base.add(right.scale(s * 1.1)).add(0, 0.95, 0).add(out.scale(-0.45)), right, up, out, 0.18, 0.15, 0.22, false);
            b.box(base.add(right.scale(s * 1.4)).add(0, 0.4, 0).add(out.scale(0.3)), right, up, out, 0.12, 0.4, 0.45, false);
        }
        return b.build(new AABB(base, base).inflate(2.5), level.getGameTime());
    }
}
