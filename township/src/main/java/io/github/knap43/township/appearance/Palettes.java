package io.github.knap43.township.appearance;

/** Colour palettes and option names shared by villagers and the character creator. */
public final class Palettes {
    public static final int[] SKIN = {
            0xF6DDC8, 0xEFCFB0, 0xE5BE98, 0xD9A980, 0xC99470, 0xB57E5A,
            0x9E6845, 0x87553A, 0x70452F, 0x5A3624, 0x47291C, 0x3A2117
    };

    public static final int[] HAIR = {
            0x1C1714, 0x3B2619, 0x5E3B22, 0x7A4A26, 0x8E3B1E, 0xB5562A,
            0xA07A45, 0xD4B06A, 0xE6D8B0, 0x8F8F8F, 0xD8D8D8
    };
    public static final String[] HAIR_NAMES = {
            "Black", "Dark brown", "Brown", "Chestnut", "Auburn", "Ginger",
            "Dark blonde", "Blonde", "Platinum", "Grey", "White"
    };

    public static final int[] EYES = {0x5A3A1F, 0x2E1E12, 0x7A6A2E, 0x3F7A3A, 0x3A6AB0, 0x7F8A96, 0xB07A2A};
    public static final String[] EYE_NAMES = {"Brown", "Dark", "Hazel", "Green", "Blue", "Grey", "Amber"};

    public static final int[] CLOTH = {
            0xEDEDE6, 0xB0B0A8, 0x4A4A4A, 0x222222, 0x6B4A2E, 0xB8946A, 0x9E2B25, 0xC7722A,
            0xD6B33A, 0x7FAF3A, 0x3E6E35, 0x2E8A8A, 0x6A9AD0, 0x2F4E9A, 0x6A3A8E, 0xD47A9A
    };
    public static final String[] CLOTH_NAMES = {
            "White", "Light grey", "Grey", "Black", "Brown", "Tan", "Red", "Orange",
            "Yellow", "Lime", "Green", "Cyan", "Light blue", "Blue", "Purple", "Pink"
    };

    public static final String[] HAIR_STYLES = {"Bald", "Buzz cut", "Short", "Tousled", "Bob", "Long", "Ponytail", "Bun"};
    public static final String[] BEARDS = {"None", "Stubble", "Moustache", "Full beard"};
    public static final String[] OUTFITS = {"T-shirt", "Long sleeves", "Tunic", "Dress", "Robe", "Apron", "Vest"};

    public static final int BALD = 0, BUZZ = 1, SHORT = 2, TOUSLED = 3, BOB = 4, LONG = 5, PONYTAIL = 6, BUN = 7;
    public static final int TEE = 0, LONG_SLEEVES = 1, TUNIC = 2, DRESS = 3, ROBE = 4, APRON = 5, VEST = 6;

    private Palettes() {
    }
}
