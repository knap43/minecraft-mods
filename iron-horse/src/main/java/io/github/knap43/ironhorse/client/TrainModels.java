package io.github.knap43.ironhorse.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import io.github.knap43.ironhorse.IronHorse;
import io.github.knap43.ironhorse.entity.CarKind;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.slf4j.Logger;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The railway cars' meshes, read from {@code assets/ironhorse/models/train}: a body and wheels for each
 * kind, in car space (x left, y up from the rail tops, z forwards), coloured from the train palette.
 * Models are the CC0 train set by Quaternius.
 */
public final class TrainModels implements ResourceManagerReloadListener {
    public static final TrainModels INSTANCE = new TrainModels();
    private static final Logger LOG = LogUtils.getLogger();
    /** Floats per vertex: position, palette u and v, normal. */
    private static final int STRIDE = 8;
    /** How far either side of the middle the exported wheels run. */
    public static final float WHEEL_X = 0.75F;

    /** Triangles, three vertices each. */
    public record Mesh(float[] data, int vertices) {
    }

    public record Wheel(Mesh mesh, float y, float z, float radius) {
    }

    /** {@code size}: width, height and length of the whole model; wheels sit {@link #WHEEL_X} either side of the middle. */
    public record CarModel(Mesh body, List<Wheel> wheels, float width, float height, float length) {
    }

    private final Map<CarKind, CarModel> models = new EnumMap<>(CarKind.class);

    private TrainModels() {
    }

    public CarModel get(CarKind kind) {
        return models.get(kind);
    }

    @Override
    public void onResourceManagerReload(ResourceManager rm) {
        models.clear();
        for (CarKind kind : CarKind.values()) {
            try {
                JsonObject man = JsonParser.parseString(read(rm, kind.id + ".json")).getAsJsonObject();
                Mesh body = parse(read(rm, man.get("body").getAsString() + ".obj"));
                List<Wheel> wheels = new ArrayList<>();
                for (JsonElement e : man.getAsJsonArray("wheels")) {
                    JsonObject w = e.getAsJsonObject();
                    var pos = w.getAsJsonArray("pos");
                    wheels.add(new Wheel(parse(read(rm, w.get("mesh").getAsString() + ".obj")),
                            pos.get(1).getAsFloat(), pos.get(2).getAsFloat(), w.get("radius").getAsFloat()));
                }
                var size = man.getAsJsonArray("size");
                models.put(kind, new CarModel(body, wheels, size.get(0).getAsFloat(), size.get(1).getAsFloat(), size.get(2).getAsFloat()));
            } catch (Exception ex) {
                LOG.error("Iron Horse: could not load the {} model", kind.id, ex);
            }
        }
    }

    private static String read(ResourceManager rm, String file) throws IOException {
        ResourceLocation loc = IronHorse.id("models/train/" + file);
        try (Reader r = rm.getResourceOrThrow(loc).openAsReader(); BufferedReader br = new BufferedReader(r)) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[8192];
            int n;
            while ((n = br.read(buf)) > 0) sb.append(buf, 0, n);
            return sb.toString();
        }
    }

    /** Reads triangles from a Wavefront OBJ file: positions, texture coordinates and normals. */
    static Mesh parse(String obj) {
        List<float[]> v = new ArrayList<>(), vt = new ArrayList<>(), vn = new ArrayList<>();
        List<float[]> out = new ArrayList<>();
        for (String line : obj.split("\n")) {
            String[] p = line.trim().split("\\s+");
            switch (p[0]) {
                case "v" -> v.add(new float[]{Float.parseFloat(p[1]), Float.parseFloat(p[2]), Float.parseFloat(p[3])});
                case "vt" -> vt.add(new float[]{Float.parseFloat(p[1]), 1 - Float.parseFloat(p[2])});
                case "vn" -> vn.add(new float[]{Float.parseFloat(p[1]), Float.parseFloat(p[2]), Float.parseFloat(p[3])});
                case "f" -> {
                    // Fan any polygon into triangles.
                    for (int k = 2; k + 1 < p.length; k++) {
                        for (String corner : new String[]{p[1], p[k], p[k + 1]}) {
                            String[] ix = corner.split("/");
                            float[] pos = v.get(Integer.parseInt(ix[0]) - 1);
                            float[] uv = ix.length > 1 && !ix[1].isEmpty() ? vt.get(Integer.parseInt(ix[1]) - 1) : new float[]{0, 0};
                            float[] n = ix.length > 2 ? vn.get(Integer.parseInt(ix[2]) - 1) : new float[]{0, 1, 0};
                            out.add(new float[]{pos[0], pos[1], pos[2], uv[0], uv[1], n[0], n[1], n[2]});
                        }
                    }
                }
                default -> {
                }
            }
        }
        float[] data = new float[out.size() * STRIDE];
        for (int i = 0; i < out.size(); i++) System.arraycopy(out.get(i), 0, data, i * STRIDE, STRIDE);
        return new Mesh(data, out.size());
    }

    /** Draws a mesh; each triangle goes down as a quad with its last corner doubled. */
    public static void draw(Mesh mesh, PoseStack pose, VertexConsumer vc, TextureAtlasSprite palette, int light) {
        draw(mesh, pose, vc, palette, light, 0);
    }

    /** As {@link #draw}, moving the left and right halves {@code spread} further apart. */
    public static void draw(Mesh mesh, PoseStack pose, VertexConsumer vc, TextureAtlasSprite palette, int light, float spread) {
        PoseStack.Pose last = pose.last();
        float[] d = mesh.data();
        for (int t = 0; t < mesh.vertices(); t += 3) {
            for (int k = 0; k < 4; k++) {
                int o = (t + Math.min(k, 2)) * STRIDE;
                vc.addVertex(last, d[o] + Math.signum(d[o]) * spread, d[o + 1], d[o + 2])
                        .setColor(255, 255, 255, 255)
                        .setUv(palette.getU(d[o + 3]), palette.getV(d[o + 4]))
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(light)
                        .setNormal(last, d[o + 5], d[o + 6], d[o + 7]);
            }
        }
    }
}
