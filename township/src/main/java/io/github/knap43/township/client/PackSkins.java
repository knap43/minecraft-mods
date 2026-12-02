package io.github.knap43.township.client;

import io.github.knap43.township.appearance.Appearance;
import io.github.knap43.township.appearance.Palettes;
import io.github.knap43.township.appearance.VillagerLooks;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Builds skins from an MCA skin pack's layers, the way MCA does: a base skin tinted from the
 * pack's colour map, a face whose irises take the eye colour, clothing as drawn, and greyscale
 * hair tinted to the hair colour.
 */
final class PackSkins {
    /** Average brightness the pack's greyscale layers are drawn around. */
    private static final float HAIR_MID = 185F, IRIS_MID = 150F;

    private PackSkins() {
    }

    /** Melanin for a skin-tone choice, spread across the colour map. */
    static float melanin(int skinTone) {
        return (skinTone + 0.5F) / Palettes.SKIN.length;
    }

    private static <T> T pick(List<T> list, int index) {
        return list.get(Math.floorMod(index, list.size()));
    }

    /** A villager, dressed for its profession; children wear the pack's children's clothes. */
    static int[] villager(UUID uuid, String profession, boolean young) {
        McaPack pack = McaPack.INSTANCE;
        Appearance a = VillagerLooks.of(uuid, profession);
        boolean female = a.slim();
        Random r = new Random(uuid.getLeastSignificantBits() * 31 + uuid.getMostSignificantBits() ^ 0x3CAL);
        List<ResourceLocation> clothes = pack.clothing(female, young ? "child" : profession);
        return compose(female,
                pick(pack.skins(female), r.nextInt(1000)),
                melanin(a.skin()), 0.25F + r.nextFloat() * 0.5F,
                pick(pack.faces(), r.nextInt(1000)), Palettes.EYES[a.eyeColor()],
                pack.hair(female).isEmpty() ? null : pick(pack.hair(female), r.nextInt(1000)), Palettes.HAIR[a.hairColor()],
                clothes.isEmpty() ? null : pick(clothes, r.nextInt(1000)));
    }

    /** A player's look from the creator's pack choices. */
    static int[] player(Appearance a) {
        McaPack pack = McaPack.INSTANCE;
        boolean female = a.slim();
        List<ResourceLocation> wardrobe = pack.wardrobe(female);
        return compose(female,
                pick(pack.skins(female), a.packSkin()),
                melanin(a.skin()), 0.5F,
                pick(pack.faces(), a.packFace()), Palettes.EYES[a.eyeColor()],
                pack.hair(female).isEmpty() ? null : pick(pack.hair(female), a.packHair()), Palettes.HAIR[a.hairColor()],
                wardrobe.isEmpty() ? null : pick(wardrobe, a.packClothing()));
    }

    /** The colour a skin tone shows up as, for the creator's swatch. */
    static int skinSwatch(int skinTone) {
        int tint = McaPack.INSTANCE.skinTint(melanin(skinTone), 0.5F);
        return multiply(0xE6CEB5, tint);
    }

    private static int[] compose(boolean female, ResourceLocation skin, float melanin, float hemoglobin,
                                 ResourceLocation face, int eyes, @Nullable ResourceLocation hair, int hairColor,
                                 @Nullable ResourceLocation clothing) {
        McaPack pack = McaPack.INSTANCE;
        int[] out = new int[64 * 64];

        int[] base = pack.pixels(skin);
        int tint = pack.skinTint(melanin, hemoglobin);
        if (base != null) {
            for (int i = 0; i < out.length; i++) {
                int c = base[i];
                if ((c >>> 24) != 0) out[i] = (c & 0xFF000000) | multiply(c, tint);
            }
        }

        int[] faceLayer = pack.pixels(face);
        if (faceLayer != null) {
            for (int i = 0; i < out.length; i++) {
                int c = faceLayer[i];
                if ((c >>> 24) == 0) continue;
                int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
                boolean grey = Math.abs(r - g) < 12 && Math.abs(g - b) < 24;
                if (grey && r > 60 && r < 200) c = (c & 0xFF000000) | scale(eyes, r / IRIS_MID);
                out[i] = over(out[i], c);
            }
        }

        int[] clothes = clothing == null ? null : pack.pixels(clothing);
        if (clothes != null) {
            for (int i = 0; i < out.length; i++) out[i] = over(out[i], clothes[i]);
        }

        int[] hairLayer = hair == null ? null : pack.pixels(hair);
        if (hairLayer != null) {
            for (int i = 0; i < out.length; i++) {
                int c = hairLayer[i];
                if ((c >>> 24) == 0) continue;
                int x = i % 64, y = i / 64;
                // On the hat layer, hats and hoods from the clothing stay on top of the hair.
                boolean hatLayer = y < 16 && x >= 32;
                if (hatLayer && clothes != null && (clothes[i] >>> 24) > 0x80) continue;
                int grey = (((c >> 16) & 0xFF) + ((c >> 8) & 0xFF) + (c & 0xFF)) / 3;
                out[i] = over(out[i], (c & 0xFF000000) | scale(hairColor, grey / HAIR_MID));
            }
        }
        return out;
    }

    private static int multiply(int rgb, int tint) {
        int r = ((rgb >> 16) & 0xFF) * ((tint >> 16) & 0xFF) / 255;
        int g = ((rgb >> 8) & 0xFF) * ((tint >> 8) & 0xFF) / 255;
        int b = (rgb & 0xFF) * (tint & 0xFF) / 255;
        return r << 16 | g << 8 | b;
    }

    private static int scale(int rgb, float f) {
        int r = Math.min(255, (int) (((rgb >> 16) & 0xFF) * f));
        int g = Math.min(255, (int) (((rgb >> 8) & 0xFF) * f));
        int b = Math.min(255, (int) ((rgb & 0xFF) * f));
        return r << 16 | g << 8 | b;
    }

    /** Alpha-blends {@code top} over {@code bottom}. */
    private static int over(int bottom, int top) {
        int ta = top >>> 24;
        if (ta == 0) return bottom;
        if (ta == 255) return top;
        int ba = bottom >>> 24;
        float a = ta / 255F;
        int outA = Math.max(ta, ba);
        int r = (int) (((top >> 16) & 0xFF) * a + ((bottom >> 16) & 0xFF) * (1 - a));
        int g = (int) (((top >> 8) & 0xFF) * a + ((bottom >> 8) & 0xFF) * (1 - a));
        int b = (int) ((top & 0xFF) * a + (bottom & 0xFF) * (1 - a));
        return outA << 24 | r << 16 | g << 8 | b;
    }
}
