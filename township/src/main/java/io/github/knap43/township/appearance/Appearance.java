package io.github.knap43.township.appearance;

import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;

import java.util.Random;

/**
 * A human look: body shape, skin, hair, face and clothing. Every field is an index into
 * {@link Palettes}, so an appearance is tiny to store and send, and textures are generated from it.
 */
public record Appearance(boolean slim, int skin, int hairStyle, int hairColor, int eyeColor, int beard,
                         int outfit, int shirt, int pants, int accent) {

    /** Field names in creator order; index 0 is the body shape. */
    public static final int FIELDS = 10;

    public static final StreamCodec<ByteBuf, Appearance> STREAM_CODEC = StreamCodec.of(
            (buf, a) -> {
                for (int v : a.toArray()) buf.writeByte(v);
            },
            buf -> {
                int[] v = new int[FIELDS];
                for (int i = 0; i < FIELDS; i++) v[i] = buf.readByte();
                return fromArray(v);
            });

    public int[] toArray() {
        return new int[]{slim ? 1 : 0, skin, hairStyle, hairColor, eyeColor, beard, outfit, shirt, pants, accent};
    }

    public static Appearance fromArray(int[] v) {
        return new Appearance(v[0] != 0,
                Mth.clamp(v[1], 0, Palettes.SKIN.length - 1),
                Mth.clamp(v[2], 0, Palettes.HAIR_STYLES.length - 1),
                Mth.clamp(v[3], 0, Palettes.HAIR.length - 1),
                Mth.clamp(v[4], 0, Palettes.EYES.length - 1),
                Mth.clamp(v[5], 0, Palettes.BEARDS.length - 1),
                Mth.clamp(v[6], 0, Palettes.OUTFITS.length - 1),
                Mth.clamp(v[7], 0, Palettes.CLOTH.length - 1),
                Mth.clamp(v[8], 0, Palettes.CLOTH.length - 1),
                Mth.clamp(v[9], 0, Palettes.CLOTH.length - 1));
    }

    /** Number of choices for each field, in {@link #toArray()} order. */
    public static int optionCount(int field) {
        return switch (field) {
            case 0 -> 2;
            case 1 -> Palettes.SKIN.length;
            case 2 -> Palettes.HAIR_STYLES.length;
            case 3 -> Palettes.HAIR.length;
            case 4 -> Palettes.EYES.length;
            case 5 -> Palettes.BEARDS.length;
            case 6 -> Palettes.OUTFITS.length;
            default -> Palettes.CLOTH.length;
        };
    }

    public String key() {
        StringBuilder sb = new StringBuilder();
        for (int v : toArray()) sb.append(Character.forDigit(v, 36));
        return sb.toString();
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putIntArray("fields", toArray());
        return tag;
    }

    public static Appearance load(CompoundTag tag) {
        int[] v = tag.getIntArray("fields");
        if (v.length != FIELDS) return random(new Random(), null);
        return fromArray(v);
    }

    /** A plausible random look. {@code slim} null picks the body shape at random too. */
    public static Appearance random(Random r, Boolean slim) {
        boolean s = slim != null ? slim : r.nextBoolean();
        int skin = r.nextInt(Palettes.SKIN.length);
        int hairColor;
        if (skin >= 7 || r.nextInt(3) == 0) {
            hairColor = r.nextInt(3);                       // black to brown
        } else if (r.nextInt(14) == 0) {
            hairColor = 9 + r.nextInt(2);                   // grey or white
        } else {
            hairColor = r.nextInt(9);
        }
        int hairStyle = s
                ? pick(r, new int[]{Palettes.SHORT, Palettes.BOB, Palettes.LONG, Palettes.LONG, Palettes.PONYTAIL, Palettes.BUN, Palettes.TOUSLED})
                : pick(r, new int[]{Palettes.BUZZ, Palettes.SHORT, Palettes.SHORT, Palettes.TOUSLED, Palettes.TOUSLED, Palettes.BALD, Palettes.BOB});
        int beard = !s && r.nextInt(100) < 38 ? 1 + r.nextInt(3) : 0;
        int eyes = skin >= 6 ? pick(r, new int[]{0, 1, 1, 2}) : r.nextInt(Palettes.EYES.length);
        int outfit = s ? pick(r, new int[]{Palettes.TEE, Palettes.LONG_SLEEVES, Palettes.DRESS, Palettes.DRESS, Palettes.TUNIC})
                : pick(r, new int[]{Palettes.TEE, Palettes.LONG_SLEEVES, Palettes.TUNIC, Palettes.VEST});
        int shirt = r.nextInt(Palettes.CLOTH.length);
        int pants = pick(r, new int[]{2, 3, 4, 5, 13, 1});
        int accent = r.nextInt(Palettes.CLOTH.length);
        return new Appearance(s, skin, hairStyle, hairColor, eyes, beard, outfit, shirt, pants, accent);
    }

    static int pick(Random r, int[] options) {
        return options[r.nextInt(options.length)];
    }
}
