package io.github.knap43.township.settlement;

import net.minecraft.util.RandomSource;

/** How grand a generated settlement is, from a few wooden cottages to a walled stone city. */
public enum SettlementTier {
    HAMLET("hamlet", 45, 22, 0.0F, 0),
    VILLAGE("village", 30, 30, 0.15F, 1),
    TOWN("town", 17, 40, 0.5F, 2),
    CITY("city", 8, 44, 0.85F, 3);

    public final String label;
    private final int weight;
    /** Half the side of the square the streets and houses fill. */
    public final int radius;
    /** Share of homes built of stone rather than timber. */
    public final float stone;
    /** Iron golems that keep the settlement. */
    public final int golems;

    SettlementTier(String label, int weight, int radius, float stone, int golems) {
        this.label = label;
        this.weight = weight;
        this.radius = radius;
        this.stone = stone;
        this.golems = golems;
    }

    /** Larger settlements are rarer. */
    public static SettlementTier roll(RandomSource random) {
        int total = 0;
        for (SettlementTier t : values()) total += t.weight;
        int r = random.nextInt(total);
        for (SettlementTier t : values()) {
            if ((r -= t.weight) < 0) return t;
        }
        return HAMLET;
    }

    public static SettlementTier byIndex(int i) {
        SettlementTier[] v = values();
        return v[Math.floorMod(i, v.length)];
    }
}
