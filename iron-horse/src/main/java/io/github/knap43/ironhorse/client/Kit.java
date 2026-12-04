package io.github.knap43.ironhorse.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

/**
 * Drawing helpers for the trains and the track: boxes, prisms and quads in block units, textured with
 * vanilla block textures at their natural size (one texture per block).
 */
public final class Kit {
    public static final int FULL_BRIGHT = 0xF000F0;

    private final PoseStack pose;
    private final VertexConsumer vc;
    private int light;
    private int r = 255, g = 255, b = 255;
    private TextureAtlasSprite sprite;

    public Kit(PoseStack pose, VertexConsumer vc, int light) {
        this.pose = pose;
        this.vc = vc;
        this.light = light;
    }

    public static TextureAtlasSprite sprite(String block) {
        return Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS)
                .apply(ResourceLocation.withDefaultNamespace("block/" + block));
    }

    public PoseStack pose() {
        return pose;
    }

    /** Sets the texture and the tint for what is drawn next. */
    public Kit tex(String block, int rgb) {
        sprite = sprite(block);
        r = (rgb >> 16) & 0xFF;
        g = (rgb >> 8) & 0xFF;
        b = rgb & 0xFF;
        return this;
    }

    public Kit tex(String block) {
        return tex(block, 0xFFFFFF);
    }

    public Kit light(int light) {
        this.light = light;
        return this;
    }

    public int light() {
        return light;
    }

    private void vertex(float x, float y, float z, float u, float v, Vector3f n, float shade) {
        vc.addVertex(pose.last(), x, y, z)
                .setColor((int) (r * shade), (int) (g * shade), (int) (b * shade), 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose.last(), n.x, n.y, n.z);
    }

    /**
     * One quad. Corners go round the quad with texture fractions (u, v) at each; the winding is turned to
     * face {@code n} whichever way the corners were given.
     */
    public void quad(float[] a, float[] b, float[] c, float[] d, Vector3f n, float shade) {
        float ex = b[0] - a[0], ey = b[1] - a[1], ez = b[2] - a[2];
        float fx = c[0] - a[0], fy = c[1] - a[1], fz = c[2] - a[2];
        float cx = ey * fz - ez * fy, cy = ez * fx - ex * fz, cz = ex * fy - ey * fx;
        float[][] q = cx * n.x + cy * n.y + cz * n.z >= 0 ? new float[][]{a, b, c, d} : new float[][]{d, c, b, a};
        for (float[] p : q) vertex(p[0], p[1], p[2], sprite.getU(p[3]), sprite.getV(p[4]), n, shade);
    }

    private static float[] p(float x, float y, float z, float u, float v) {
        return new float[]{x, y, z, u, v};
    }

    /** A box, every face tiled with the texture at one texture per block. */
    public void box(double x0, double y0, double z0, double x1, double y1, double z1) {
        box(x0, y0, z0, x1, y1, z1, true);
    }

    public void box(double x0, double y0, double z0, double x1, double y1, double z1, boolean bottom) {
        float ax = (float) Math.min(x0, x1), bx = (float) Math.max(x0, x1);
        float ay = (float) Math.min(y0, y1), by = (float) Math.max(y0, y1);
        float az = (float) Math.min(z0, z1), bz = (float) Math.max(z0, z1);
        // Top and bottom: x across, z along.
        face(2, by, ax, bx, az, bz, new Vector3f(0, 1, 0), 1F);
        if (bottom) face(2, ay, ax, bx, az, bz, new Vector3f(0, -1, 0), 0.5F);
        // Sides facing ±x: z across, y up.
        face(0, bx, az, bz, ay, by, new Vector3f(1, 0, 0), 0.8F);
        face(0, ax, az, bz, ay, by, new Vector3f(-1, 0, 0), 0.8F);
        // Sides facing ±z: x across, y up.
        face(1, bz, ax, bx, ay, by, new Vector3f(0, 0, 1), 0.9F);
        face(1, az, ax, bx, ay, by, new Vector3f(0, 0, -1), 0.9F);
    }

    /**
     * A flat face at {@code at} on axis {@code axis} (0 = x, 1 = z, 2 = y), spanning [s0,s1]×[t0,t1] in the
     * other two axes, cut into one-block tiles so the texture keeps its size.
     */
    private void face(int axis, float at, float s0, float s1, float t0, float t1, Vector3f n, float shade) {
        for (float s = s0; s < s1 - 1e-4F; s = Math.min(s1, (float) Math.floor(s + 1 + 1e-4F))) {
            float sEnd = Math.min(s1, (float) Math.floor(s + 1 + 1e-4F));
            for (float t = t0; t < t1 - 1e-4F; t = Math.min(t1, (float) Math.floor(t + 1 + 1e-4F))) {
                float tEnd = Math.min(t1, (float) Math.floor(t + 1 + 1e-4F));
                float us = frac(s), ue = us + (sEnd - s), vs = 1 - frac(t) - (tEnd - t), ve = 1 - frac(t);
                if (ue > 1.0001F) ue = 1;
                float[] a, b, c, d;
                switch (axis) {
                    case 0 -> {
                        a = p(at, t, s, us, ve);
                        b = p(at, t, sEnd, ue, ve);
                        c = p(at, tEnd, sEnd, ue, vs);
                        d = p(at, tEnd, s, us, vs);
                    }
                    case 1 -> {
                        a = p(s, t, at, us, ve);
                        b = p(sEnd, t, at, ue, ve);
                        c = p(sEnd, tEnd, at, ue, vs);
                        d = p(s, tEnd, at, us, vs);
                    }
                    default -> {
                        float vs2 = frac(t), ve2 = vs2 + (tEnd - t);
                        if (ve2 > 1.0001F) ve2 = 1;
                        a = p(s, at, t, us, vs2);
                        b = p(sEnd, at, t, ue, vs2);
                        c = p(sEnd, at, tEnd, ue, ve2);
                        d = p(s, at, tEnd, us, ve2);
                    }
                }
                quad(a, b, c, d, n, shade);
            }
        }
    }

    private static float frac(float v) {
        float f = v - (float) Math.floor(v + 1e-4F);
        return f < 0 ? 0 : f;
    }

    /**
     * A prism around the z axis through (cx, cy): {@code sides} faces of radius {@code radius} from z0 to z1,
     * turned by {@code turn} radians, with end caps.
     */
    public void prismZ(double cx, double cy, double z0, double z1, double radius, int sides, double turn, boolean caps) {
        float rr = (float) radius;
        for (int k = 0; k < sides; k++) {
            double a0 = turn + Math.PI * 2 * k / sides + Math.PI / sides;
            double a1 = turn + Math.PI * 2 * (k + 1) / sides + Math.PI / sides;
            double am = (a0 + a1) / 2;
            float x0 = (float) (cx + Math.cos(a0) * rr), y0 = (float) (cy + Math.sin(a0) * rr);
            float x1 = (float) (cx + Math.cos(a1) * rr), y1 = (float) (cy + Math.sin(a1) * rr);
            Vector3f n = new Vector3f((float) Math.cos(am), (float) Math.sin(am), 0);
            float shade = 0.75F + 0.25F * Math.max(0, n.y);
            for (double z = z0; z < z1 - 1e-4; z = Math.min(z1, Math.floor(z + 1 + 1e-4))) {
                double ze = Math.min(z1, Math.floor(z + 1 + 1e-4));
                float vs = (float) (z - Math.floor(z)), ve = vs + (float) (ze - z);
                float u0 = (float) k / sides, u1 = (float) (k + 1) / sides;
                quad(p(x0, y0, (float) z, u0, vs), p(x1, y1, (float) z, u1, vs),
                        p(x1, y1, (float) ze, u1, Math.min(1, ve)), p(x0, y0, (float) ze, u0, Math.min(1, ve)), n, shade);
            }
            if (caps) {
                for (int end = 0; end < 2; end++) {
                    float z = (float) (end == 0 ? z0 : z1);
                    Vector3f cn = new Vector3f(0, 0, end == 0 ? -1 : 1);
                    float cu = 0.5F, cv = 0.5F;
                    float[] c = p((float) cx, (float) cy, z, cu, cv);
                    float[] pa = p(x0, y0, z, 0.5F + (float) Math.cos(a0) * 0.5F, 0.5F - (float) Math.sin(a0) * 0.5F);
                    float[] pb = p(x1, y1, z, 0.5F + (float) Math.cos(a1) * 0.5F, 0.5F - (float) Math.sin(a1) * 0.5F);
                    quad(c, pa, pb, pb, cn, 0.85F);
                }
            }
        }
    }

    /** A prism standing upright around (cx, cz), from y0 to y1. */
    public void prismY(double cx, double y0, double y1, double cz, double radius, int sides) {
        pose.pushPose();
        pose.translate(cx, 0, cz);
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        // After the turn, z runs up and y runs towards -z.
        prismZ(0, 0, y0, y1, radius, sides, 0, true);
        pose.popPose();
    }

    /** A wheel on an axle across the car (along x), centred at (cx, cy, cz), turned by {@code turn} radians. */
    public void wheel(double cx, double cy, double cz, double radius, double thickness, double turn,
                      String rim, int rimRgb, String face, int faceRgb) {
        pose.pushPose();
        pose.translate(cx, cy, cz);
        pose.mulPose(Axis.YP.rotationDegrees(90));
        tex(rim, rimRgb);
        prismZ(0, 0, -thickness / 2, thickness / 2, radius, 12, turn, false);
        tex(face, faceRgb);
        prismZ(0, 0, -thickness / 2 - 0.01, thickness / 2 + 0.01, radius * 0.82, 12, turn, true);
        // A spoke bar across the face so you can see it turn.
        tex(rim, rimRgb);
        pose.mulPose(Axis.ZP.rotation((float) turn));
        box(-radius * 0.8, -0.06, -thickness / 2 - 0.03, radius * 0.8, 0.06, thickness / 2 + 0.03);
        pose.popPose();
    }
}
