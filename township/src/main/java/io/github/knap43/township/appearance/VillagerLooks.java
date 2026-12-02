package io.github.knap43.township.appearance;

import java.util.Random;
import java.util.UUID;

/**
 * Villager looks are derived from the villager's UUID, so every client works out the same face
 * without any syncing, and from its profession, which decides the working clothes.
 */
public final class VillagerLooks {
    private VillagerLooks() {
    }

    static Random random(UUID uuid, long salt) {
        return new Random(uuid.getMostSignificantBits() ^ Long.rotateLeft(uuid.getLeastSignificantBits(), 17) ^ salt);
    }

    public static boolean isFemale(UUID uuid) {
        return random(uuid, 0x5EEDL).nextBoolean();
    }

    /** Relative body height, about ±4 %, women a touch shorter on average. */
    public static float heightScale(UUID uuid) {
        Random r = random(uuid, 0x7A11L);
        float base = isFemale(uuid) ? 0.95F : 1.0F;
        return base + (r.nextFloat() - 0.5F) * 0.08F;
    }

    public static Appearance of(UUID uuid, String profession) {
        Appearance base = Appearance.random(random(uuid, 0L), isFemale(uuid));
        Random r = random(uuid, 0xC10FL);
        int[] v = base.toArray();
        int outfit = v[6], shirt = v[7], pants = v[8], accent = v[9];
        switch (profession) {
            case "farmer" -> { outfit = Palettes.TUNIC; shirt = pick(r, 5, 8, 10); pants = 4; accent = 4; }
            case "fisherman" -> { outfit = Palettes.LONG_SLEEVES; shirt = pick(r, 11, 13, 12); pants = 5; }
            case "shepherd" -> { outfit = Palettes.TUNIC; shirt = 0; pants = 4; accent = 5; }
            case "fletcher" -> { outfit = Palettes.VEST; shirt = pick(r, 0, 5); accent = 10; pants = 4; }
            case "librarian" -> { outfit = Palettes.ROBE; shirt = 6; accent = 0; }
            case "cartographer" -> { outfit = Palettes.LONG_SLEEVES; shirt = 12; pants = 4; }
            case "cleric" -> { outfit = Palettes.ROBE; shirt = 14; accent = 8; }
            case "armorer" -> { outfit = Palettes.APRON; shirt = pick(r, 1, 5); accent = 2; pants = 3; }
            case "weaponsmith" -> { outfit = Palettes.APRON; shirt = pick(r, 2, 6); accent = 3; pants = 3; }
            case "toolsmith" -> { outfit = Palettes.APRON; shirt = pick(r, 0, 13); accent = 4; pants = 3; }
            case "butcher" -> { outfit = Palettes.APRON; shirt = 6; accent = 0; pants = 4; }
            case "leatherworker" -> { outfit = Palettes.APRON; shirt = pick(r, 5, 10); accent = 4; pants = 5; }
            case "mason" -> { outfit = Palettes.LONG_SLEEVES; shirt = 1; pants = 2; }
            case "nitwit" -> { outfit = Palettes.TEE; shirt = 10; pants = 4; }
            default -> { }
        }
        v[6] = outfit;
        v[7] = shirt;
        v[8] = pants;
        v[9] = accent;
        return Appearance.fromArray(v);
    }

    private static int pick(Random r, int... options) {
        return options[r.nextInt(options.length)];
    }
}
