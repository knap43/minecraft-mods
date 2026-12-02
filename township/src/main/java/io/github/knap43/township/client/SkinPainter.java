package io.github.knap43.township.client;

import io.github.knap43.township.appearance.Appearance;
import io.github.knap43.township.appearance.Palettes;

/**
 * Paints a 64×64 player-layout skin from an {@link Appearance}, pixel by pixel, so no artwork is
 * shipped and every combination of features is possible.
 */
final class SkinPainter {
    enum Face { TOP, BOTTOM, RIGHT, FRONT, LEFT, BACK }

    /** Colour for a pixel of a face, or 0 to leave it as it is. x runs across, y down. */
    interface Shader {
        int color(Face face, int x, int y, int w, int h);
    }

    private record Box(int u, int v, int w, int h, int d) {
    }

    private static final Box HEAD = new Box(0, 0, 8, 8, 8), HAT = new Box(32, 0, 8, 8, 8);
    private static final Box BODY = new Box(16, 16, 8, 12, 4), JACKET = new Box(16, 32, 8, 12, 4);
    private static final Box R_LEG = new Box(0, 16, 4, 12, 4), R_PANTS = new Box(0, 32, 4, 12, 4);
    private static final Box L_LEG = new Box(16, 48, 4, 12, 4), L_PANTS = new Box(0, 48, 4, 12, 4);

    private final int[] px = new int[64 * 64];
    private final Appearance a;
    private final Box rArm, lArm, rSleeve, lSleeve;
    private final int skin, hair, eyes, shirt, pants, accent, shoes;
    private final long seed;

    private SkinPainter(Appearance a) {
        this.a = a;
        int aw = a.slim() ? 3 : 4;
        rArm = new Box(40, 16, aw, 12, 4);
        lArm = new Box(32, 48, aw, 12, 4);
        rSleeve = new Box(40, 32, aw, 12, 4);
        lSleeve = new Box(48, 48, aw, 12, 4);
        skin = Palettes.SKIN[a.skin()];
        hair = Palettes.HAIR[a.hairColor()];
        eyes = Palettes.EYES[a.eyeColor()];
        shirt = Palettes.CLOTH[a.shirt()];
        pants = Palettes.CLOTH[a.pants()];
        accent = Palettes.CLOTH[a.accent()];
        shoes = a.pants() == 3 ? 0x2A2420 : 0x3B2A1E;
        seed = a.key().hashCode() * 0x9E3779B97F4A7C15L;
    }

    /** ARGB pixels, row-major. */
    static int[] paint(Appearance a) {
        SkinPainter p = new SkinPainter(a);
        p.skinPass();
        p.clothesPass();
        p.facePass();
        p.hairPass();
        p.beardPass();
        return p.px;
    }

    // ---- colour helpers --------------------------------------------------------------------

    private static int opaque(int rgb) {
        return 0xFF000000 | rgb & 0xFFFFFF;
    }

    private static int shade(int rgb, double f) {
        int r = (int) Math.min(255, ((rgb >> 16) & 0xFF) * f);
        int g = (int) Math.min(255, ((rgb >> 8) & 0xFF) * f);
        int b = (int) Math.min(255, (rgb & 0xFF) * f);
        return opaque(r << 16 | g << 8 | b);
    }

    private static int mix(int x, int y, double t) {
        int r = (int) (((x >> 16) & 0xFF) * (1 - t) + ((y >> 16) & 0xFF) * t);
        int g = (int) (((x >> 8) & 0xFF) * (1 - t) + ((y >> 8) & 0xFF) * t);
        int b = (int) ((x & 0xFF) * (1 - t) + (y & 0xFF) * t);
        return opaque(r << 16 | g << 8 | b);
    }

    /** Deterministic per-pixel noise in [-1, 1]. */
    private double noise(int x, int y, int salt) {
        long h = seed ^ (x * 0x632BE59BD9B4E019L) ^ (y * 0x85157AF5L) ^ (salt * 0x9E3779B1L);
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return ((h & 0xFFFF) / 32767.5) - 1.0;
    }

    private int textured(int rgb, int x, int y, int salt, double amount) {
        return shade(rgb, 1.0 + noise(x, y, salt) * amount);
    }

    // ---- box painting ----------------------------------------------------------------------

    private void box(Box b, Shader s) {
        face(b, Face.TOP, b.u + b.d, b.v, b.w, b.d, s);
        face(b, Face.BOTTOM, b.u + b.d + b.w, b.v, b.w, b.d, s);
        face(b, Face.RIGHT, b.u, b.v + b.d, b.d, b.h, s);
        face(b, Face.FRONT, b.u + b.d, b.v + b.d, b.w, b.h, s);
        face(b, Face.LEFT, b.u + b.d + b.w, b.v + b.d, b.d, b.h, s);
        face(b, Face.BACK, b.u + 2 * b.d + b.w, b.v + b.d, b.w, b.h, s);
    }

    private void face(Box b, Face f, int x0, int y0, int w, int h, Shader s) {
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int c = s.color(f, x, y, w, h);
                if (c != 0) px[(y0 + y) * 64 + x0 + x] = c;
            }
        }
    }

    /** True for the column of a side face that touches the front face. */
    private static boolean frontEdge(Face f, int x, int w, int cols) {
        return f == Face.RIGHT ? x >= w - cols : f == Face.LEFT && x < cols;
    }

    // ---- passes ----------------------------------------------------------------------------

    private void skinPass() {
        Shader s = (f, x, y, w, h) -> {
            double light = switch (f) {
                case TOP -> 1.04;
                case BOTTOM -> 0.86;
                case BACK -> 0.92;
                case LEFT, RIGHT -> 0.95;
                default -> 1.0;
            };
            return textured(shade(skin, light), x + f.ordinal() * 13, y, 1, 0.025);
        };
        for (Box b : new Box[]{HEAD, BODY, rArm, lArm, R_LEG, L_LEG}) box(b, s);
    }

    private void clothesPass() {
        int outfit = a.outfit();
        boolean longSleeves = outfit != Palettes.TEE && outfit != Palettes.DRESS;
        boolean skirted = outfit == Palettes.DRESS;
        boolean robe = outfit == Palettes.ROBE;

        // Torso.
        box(BODY, (f, x, y, w, h) -> {
            if (f == Face.FRONT && y == 0 && (x == 3 || x == 4) && (outfit == Palettes.TEE || skirted)) return 0;
            int c = shirt;
            if ((outfit == Palettes.TEE || outfit == Palettes.LONG_SLEEVES || outfit == Palettes.APRON || outfit == Palettes.VEST)
                    && f != Face.TOP && y >= 10) c = pants;
            if (outfit == Palettes.TUNIC && f != Face.TOP && f != Face.BOTTOM && y == 8) c = accent;
            if (robe && f == Face.FRONT && (x == 3 || x == 4)) c = accent;
            if (f == Face.BOTTOM) c = robe || skirted ? shirt : pants;
            return textured(c, x + f.ordinal() * 7, y, 2, 0.035);
        });

        // Arms: sleeves down to the elbow or the wrist.
        Shader arm = (f, x, y, w, h) -> {
            int sleeve = longSleeves ? 11 : 4;
            if (f == Face.TOP) return textured(shirt, x, y, 3, 0.035);
            if (f == Face.BOTTOM || y >= sleeve) return 0;
            int c = y == sleeve - 1 && longSleeves ? shade(shirt, 0.88) : shirt;
            return textured(c, x + f.ordinal() * 5, y, 3, 0.035);
        };
        box(rArm, arm);
        box(lArm, arm);

        // Legs: trousers and shoes, bare legs under a dress, robe to the ankle.
        Shader leg = (f, x, y, w, h) -> {
            if (f == Face.BOTTOM || y >= 10 && f != Face.TOP) return textured(shoes, x, y, 4, 0.05);
            if (skirted) return f == Face.TOP ? textured(shirt, x, y, 4, 0.03) : 0;
            int c = robe ? shirt : pants;
            if (robe && y == 9) c = accent;
            return textured(c, x + f.ordinal() * 3, y, 4, 0.035);
        };
        box(R_LEG, leg);
        box(L_LEG, leg);

        // Overlays: skirt or tunic hem on the legs, apron, vest.
        Shader overLeg = (f, x, y, w, h) -> {
            if (f == Face.TOP || f == Face.BOTTOM) return 0;
            if (skirted && y <= 6) return textured(y == 6 ? shade(shirt, 0.85) : shirt, x + f.ordinal() * 3, y, 5, 0.04);
            if (outfit == Palettes.TUNIC && y <= 2) return textured(shirt, x + f.ordinal() * 3, y, 5, 0.04);
            if (outfit == Palettes.APRON && f == Face.FRONT && y <= 5) return textured(accent, x, y, 6, 0.04);
            return 0;
        };
        box(R_PANTS, overLeg);
        box(L_PANTS, overLeg);

        if (outfit == Palettes.APRON) {
            box(JACKET, (f, x, y, w, h) -> {
                if (f == Face.FRONT && y >= 2 && x >= 1 && x <= 6) return textured(accent, x, y, 7, 0.04);
                if (f == Face.FRONT && y < 2 && (x == 1 || x == 6)) return shade(accent, 0.85);
                if (f == Face.BACK && y == 6) return shade(accent, 0.85);
                if ((f == Face.LEFT || f == Face.RIGHT) && y == 6) return shade(accent, 0.85);
                return 0;
            });
        } else if (outfit == Palettes.VEST) {
            box(JACKET, (f, x, y, w, h) -> {
                if (f == Face.TOP || f == Face.BOTTOM || y > 9) return 0;
                if (f == Face.FRONT && x >= 2 && x <= 5) return 0;
                return textured(accent, x + f.ordinal() * 7, y, 8, 0.05);
            });
        }
    }

    private void facePass() {
        int white = 0xFFF2F2EE;
        int brow = a.hairStyle() == Palettes.BALD ? shade(skin, 0.7) : shade(hair, 0.85);
        int lip = mix(skin, 0x8A3A3A, a.slim() ? 0.45 : 0.25);
        box(HEAD, (f, x, y, w, h) -> {
            if (f != Face.FRONT) return 0;
            if (y == 3 && (x == 1 || x == 2 || x == 5 || x == 6)) return brow;
            if (y == 4) {
                if (x == 1 || x == 6) return white;
                if (x == 2 || x == 5) return opaque(eyes);
            }
            if (y == 5 && (x == 3 || x == 4)) return shade(skin, 0.9);
            if (y == 6 && (x == 3 || x == 4)) return lip;
            return 0;
        });
    }

    private void hairPass() {
        int style = a.hairStyle();
        if (style == Palettes.BALD) return;
        int base = style == Palettes.BUZZ ? mix(hair, skin, 0.35) : hair;
        int front, side, back;
        switch (style) {
            case Palettes.BUZZ -> { front = 1; side = 2; back = 3; }
            case Palettes.SHORT -> { front = 2; side = 3; back = 5; }
            case Palettes.TOUSLED -> { front = 2; side = 4; back = 6; }
            case Palettes.BOB -> { front = 2; side = 7; back = 7; }
            case Palettes.LONG -> { front = 2; side = 8; back = 8; }
            default -> { front = 1; side = 3; back = 6; }  // ponytail, bun
        }
        int frontRows = front, sideRows = side, backRows = back;
        box(HEAD, (f, x, y, w, h) -> {
            boolean on = switch (f) {
                case TOP -> true;
                case FRONT -> y < frontRows
                        || style == Palettes.TOUSLED && y == 2 && (x == 0 || x == 1 || x == 5 || x == 7)
                        || (style == Palettes.LONG || style == Palettes.BOB) && (x == 0 || x == 7) && y < 6;
                case LEFT, RIGHT -> y < sideRows || frontEdge(f, x, w, 1) && y < sideRows + 2 && style != Palettes.BUZZ;
                case BACK -> y < backRows;
                case BOTTOM -> false;
            };
            return on ? strand(base, x, y, f) : 0;
        });

        // Volume on the hat layer.
        box(HAT, (f, x, y, w, h) -> {
            boolean on = switch (style) {
                case Palettes.TOUSLED -> f == Face.TOP && noise(x, y, 11) > -0.2
                        || (f == Face.LEFT || f == Face.RIGHT || f == Face.BACK) && y < 2 && noise(x, y, 12) > 0;
                case Palettes.BOB -> f == Face.TOP || (f == Face.LEFT || f == Face.RIGHT || f == Face.BACK) && y < 7
                        && !(frontEdge(f, x, w, 1) && y > 4);
                case Palettes.LONG -> f == Face.TOP || f == Face.BACK || (f == Face.LEFT || f == Face.RIGHT) && !frontEdge(f, x, w, 2);
                case Palettes.PONYTAIL -> f == Face.BACK && (x == 3 || x == 4) && y >= 4;
                case Palettes.BUN -> f == Face.BACK && x >= 2 && x <= 5 && y <= 2 || f == Face.TOP && x >= 2 && x <= 5 && y >= 5;
                default -> false;
            };
            return on ? strand(shade(base, 1.06), x, y, f) : 0;
        });

        // Long hair and ponytails fall onto the back.
        if (style == Palettes.LONG || style == Palettes.PONYTAIL) {
            box(JACKET, (f, x, y, w, h) -> {
                if (f != Face.BACK) return 0;
                boolean on = style == Palettes.LONG ? y < 5 && !(y == 4 && (x == 0 || x == 7))
                        : (x == 3 || x == 4) && y < 5;
                return on ? strand(base, x, y, f) : 0;
            });
        }
    }

    private int strand(int base, int x, int y, Face f) {
        double n = noise(x, f.ordinal(), 21) * 0.08 + ((x + f.ordinal()) % 3 == 0 ? -0.06 : 0.02) + noise(x, y, 22) * 0.04;
        return shade(base, 1.0 + n);
    }

    private void beardPass() {
        int beard = a.beard();
        if (beard == 0) return;
        int dark = shade(hair, 0.95);
        box(HEAD, (f, x, y, w, h) -> {
            switch (beard) {
                case 1 -> {
                    boolean area = f == Face.FRONT && y >= 6 && !(y == 6 && (x == 3 || x == 4))
                            || frontEdge(f, x, w, 2) && y >= 5;
                    return area && noise(x, y, 31 + f.ordinal()) > -0.2 ? mix(skin, hair, 0.4) : 0;
                }
                case 2 -> {
                    return f == Face.FRONT && y == 5 && x >= 2 && x <= 5 ? dark : 0;
                }
                default -> {
                    if (f == Face.FRONT) {
                        if (y == 5 && x >= 2 && x <= 5) return dark;
                        if (y == 6 && (x <= 2 || x >= 5)) return strand(hair, x, y, f);
                        if (y == 7) return strand(hair, x, y, f);
                    }
                    if (frontEdge(f, x, w, 3) && y >= 4) return strand(hair, x, y, f);
                    if (f == Face.BOTTOM && y < 3) return strand(hair, x, y, f);
                    return 0;
                }
            }
        });
    }
}
