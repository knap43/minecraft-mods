package io.github.knap43.township.client;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.knap43.township.Township;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds Minecraft Comes Alive skin layers in the loaded resource packs (or in MCA itself), so
 * villagers and players can be dressed from them. Works without MCA installed: only the textures
 * under {@code assets/mca/skins} are needed.
 */
public final class McaPack implements ResourceManagerReloadListener {
    public static final McaPack INSTANCE = new McaPack();

    private static final String NS = "mca";
    private static final Pattern LAYER = Pattern.compile("skins/(skin|hair)/(male|female)/(\\d+)\\.png");
    private static final Pattern FACE = Pattern.compile("skins/face/normal/(\\d+)\\.png");
    private static final Pattern CLOTHING = Pattern.compile("skins/clothing/normal/(male|female|neutral)/([a-z0-9_]+)/(\\d+)\\.png");
    /** Clothing folders for the young, kept out of the adults' wardrobe. */
    private static final List<String> YOUNG = List.of("baby", "toddler", "child");

    private final Map<String, List<ResourceLocation>> skins = new HashMap<>();
    private final Map<String, List<ResourceLocation>> hair = new HashMap<>();
    private final List<ResourceLocation> faces = new ArrayList<>();
    /** gender → profession → textures; "neutral" is shared by both genders. */
    private final Map<String, Map<String, List<ResourceLocation>>> clothing = new HashMap<>();
    private final Map<ResourceLocation, int[]> pixels = new HashMap<>();
    @Nullable
    private int[] skinColormap;
    private int generation;

    private McaPack() {
    }

    public boolean available() {
        return !skins(false).isEmpty() && !skins(true).isEmpty() && !faces.isEmpty()
                && (!clothing.getOrDefault("male", Map.of()).isEmpty() || !clothing.getOrDefault("neutral", Map.of()).isEmpty());
    }

    /** Changes whenever the textures are reloaded, so cached skins can be rebuilt. */
    public int generation() {
        return generation;
    }

    private static String gender(boolean female) {
        return female ? "female" : "male";
    }

    public List<ResourceLocation> skins(boolean female) {
        return skins.getOrDefault(gender(female), List.of());
    }

    public List<ResourceLocation> hair(boolean female) {
        return hair.getOrDefault(gender(female), List.of());
    }

    public List<ResourceLocation> faces() {
        return faces;
    }

    /** Clothes for a profession, falling back to the shared set and then to everyday clothes. */
    public List<ResourceLocation> clothing(boolean female, String profession) {
        List<ResourceLocation> out = new ArrayList<>(clothing.getOrDefault(gender(female), Map.of()).getOrDefault(profession, List.of()));
        out.addAll(clothing.getOrDefault("neutral", Map.of()).getOrDefault(profession, List.of()));
        if (out.isEmpty() && !profession.equals("none")) return clothing(female, "none");
        return out;
    }

    /** Every adult outfit for a gender, for the character creator. */
    public List<ResourceLocation> wardrobe(boolean female) {
        List<ResourceLocation> out = new ArrayList<>();
        for (String g : List.of(gender(female), "neutral")) {
            clothing.getOrDefault(g, Map.of()).forEach((profession, list) -> {
                if (!YOUNG.contains(profession)) out.addAll(list);
            });
        }
        return out;
    }

    /** Skin tint from the pack's colour map, as MCA picks it from melanin and haemoglobin. */
    public int skinTint(float melanin, float hemoglobin) {
        int[] map = skinColormap;
        if (map == null || map.length < 3) return 0xFFFFFF;
        int w = map[0], h = map[1];
        int x = Math.max(0, Math.min(w - 1, (int) Math.floor(melanin * w)));
        int y = Math.max(0, Math.min(h - 1, (int) Math.floor(hemoglobin * h)));
        return map[2 + y * w + x] & 0xFFFFFF;
    }

    /** ARGB pixels of a layer, scaled to 64×64; null if it cannot be read. */
    @Nullable
    public int[] pixels(ResourceLocation id) {
        if (pixels.containsKey(id)) return pixels.get(id);
        int[] px = read(Minecraft.getInstance().getResourceManager(), id, 64, 64);
        pixels.put(id, px);
        return px;
    }

    @Nullable
    private static int[] read(ResourceManager rm, ResourceLocation id, int outW, int outH) {
        Optional<Resource> res = rm.getResource(id);
        if (res.isEmpty()) return null;
        try (InputStream in = res.get().open(); NativeImage img = NativeImage.read(in)) {
            int w = outW > 0 ? outW : img.getWidth();
            int h = outH > 0 ? outH : img.getHeight();
            int[] out = new int[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int abgr = img.getPixelRGBA(x * img.getWidth() / w, y * img.getHeight() / h);
                    out[y * w + x] = (abgr & 0xFF00FF00) | ((abgr >> 16) & 0xFF) | ((abgr & 0xFF) << 16);
                }
            }
            return out;
        } catch (Exception e) {
            Township.LOG.warn("Could not read MCA skin layer {}", id, e);
            return null;
        }
    }

    @Override
    public void onResourceManagerReload(ResourceManager rm) {
        skins.clear();
        hair.clear();
        faces.clear();
        clothing.clear();
        pixels.clear();
        skinColormap = null;
        generation++;

        Map<String, TreeMap<Integer, ResourceLocation>> skinSets = new HashMap<>(), hairSets = new HashMap<>();
        TreeMap<Integer, ResourceLocation> faceSet = new TreeMap<>();
        Map<String, Map<String, TreeMap<Integer, ResourceLocation>>> clothSets = new HashMap<>();
        for (ResourceLocation id : rm.listResources("skins", l -> l.getNamespace().equals(NS) && l.getPath().endsWith(".png")).keySet()) {
            String path = id.getPath();
            Matcher m;
            if ((m = LAYER.matcher(path)).matches()) {
                (m.group(1).equals("skin") ? skinSets : hairSets).computeIfAbsent(m.group(2), k -> new TreeMap<>())
                        .put(Integer.parseInt(m.group(3)), id);
            } else if ((m = FACE.matcher(path)).matches()) {
                faceSet.put(Integer.parseInt(m.group(1)), id);
            } else if ((m = CLOTHING.matcher(path)).matches()) {
                clothSets.computeIfAbsent(m.group(1), k -> new TreeMap<>())
                        .computeIfAbsent(m.group(2), k -> new TreeMap<>())
                        .put(Integer.parseInt(m.group(3)), id);
            }
        }
        skinSets.forEach((g, set) -> skins.put(g, new ArrayList<>(set.values())));
        hairSets.forEach((g, set) -> hair.put(g, new ArrayList<>(set.values())));
        faces.addAll(faceSet.values());
        clothSets.forEach((g, byProfession) -> {
            Map<String, List<ResourceLocation>> sorted = new TreeMap<>(Comparator.naturalOrder());
            byProfession.forEach((p, set) -> sorted.put(p, new ArrayList<>(set.values())));
            clothing.put(g, sorted);
        });

        ResourceLocation colormap = ResourceLocation.fromNamespaceAndPath(NS, "textures/colormap/villager_skin.png");
        int[] map = read(rm, colormap, 0, 0);
        if (map != null) {
            Optional<Resource> res = rm.getResource(colormap);
            try (InputStream in = res.orElseThrow().open(); NativeImage img = NativeImage.read(in)) {
                int[] withSize = new int[map.length + 2];
                withSize[0] = img.getWidth();
                withSize[1] = img.getHeight();
                System.arraycopy(map, 0, withSize, 2, map.length);
                skinColormap = withSize;
            } catch (Exception e) {
                skinColormap = null;
            }
        }
        SkinFactory.clear();
        if (available()) {
            Township.LOG.info("Using MCA skin layers: {} skins, {} faces, {} hair styles, {} outfits",
                    skins(false).size() + skins(true).size(), faces.size(), hair(false).size() + hair(true).size(),
                    wardrobe(false).size() + wardrobe(true).size());
        }
    }
}
