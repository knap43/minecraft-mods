package io.github.knap43.township.settlement;

import net.minecraft.util.RandomSource;

/** Names for generated settlements, with endings that suit their size. */
public final class PlaceNames {
    private static final String[] STEMS = {
            "Ash", "Oak", "Thorn", "Wil", "Brack", "Stan", "Hal", "Mar", "Ely", "Ken", "Rother", "Gold",
            "Elder", "Cold", "Kings", "Win", "Black", "White", "Red", "Hart", "Bram", "Fen", "Lang", "Whit",
            "Dun", "Ald", "Bur", "Elm", "High", "Brook", "Mill", "Stone", "Hazel", "Raven", "Wolf", "Bar",
            "Sel", "Tarn", "Ox", "Ember", "Frost", "Glen", "Haw", "Lark", "Moss", "North", "South", "West"
    };
    private static final String[][] ENDINGS = {
            {"ley", "stead", "wick", "thorpe", "combe", "hurst", "cote", "dale"},
            {"ham", "ton", "by", "field", "ford", "well", "worth", "holm"},
            {"bury", "bridge", "minster", "port", "market", "haven", "gate"},
            {"chester", "borough", "caster", "burgh", "hold", "crown"}
    };

    private PlaceNames() {
    }

    /** A name for a player's town, with an ending of any size: it may yet grow into it. */
    public static String generate(RandomSource random) {
        return generate(random, SettlementTier.values()[random.nextInt(SettlementTier.values().length)]);
    }

    public static String generate(RandomSource random, SettlementTier tier) {
        String[] endings = ENDINGS[tier.ordinal()];
        return STEMS[random.nextInt(STEMS.length)] + endings[random.nextInt(endings.length)];
    }
}
