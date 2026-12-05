package io.github.knap43.township.client;

/**
 * Tidies a generated skin for animation packs that read the skin's unused corners, such as Fresh
 * Moves with animated eyes (through Entity Model Features). Such packs draw eyes, brows and lids
 * from whatever those corners hold, so they must be empty, apart from an eye template matching the
 * face, which lets the eyes blink and follow the character's gaze.
 */
final class SkinEyes {
    /** The parts of a 64×64 skin no vanilla model part uses, as {x0, y0, x1, y1}, exclusive. */
    private static final int[][] UNUSED = {
            {0, 0, 8, 8}, {24, 0, 40, 8}, {56, 0, 64, 8},
            {0, 16, 4, 20}, {12, 16, 20, 20}, {36, 16, 44, 20}, {52, 16, 56, 20}, {56, 16, 64, 48},
            {0, 32, 4, 36}, {12, 32, 20, 36}, {36, 32, 44, 36}, {52, 32, 56, 36},
            {0, 48, 4, 52}, {12, 48, 20, 52}, {28, 48, 36, 52}, {44, 48, 52, 52}, {60, 48, 64, 52},
    };
    /** Where the front of the head starts on the skin. */
    private static final int FACE_X = 8, FACE_Y = 8;

    private SkinEyes() {
    }

    /** Clears the unused corners of {@code px} (ARGB, 64×64) and writes an eye template for the face. */
    static void apply(int[] px) {
        for (int[] r : UNUSED) {
            for (int y = r[1]; y < r[3]; y++) for (int x = r[0]; x < r[2]; x++) px[y * 64 + x] = 0;
        }
        // Fresh Moves keeps one template per height of eye: eyes on face row 6, 5, 4 or 3 read rows
        // 6–7, 4–5, 2–3 or 0–1 of the corner at x 4–7. Its eyes sit at face columns 1–2 and 5–6.
        for (int row = 3; row <= 6; row++) {
            int[] right = eye(px, row, 1, 2), left = eye(px, row, 6, 5);
            if (right == null || left == null) continue;
            int lidY = 2 * row - 6, eyeY = lidY + 1;
            int lid = px[(FACE_Y + row) * 64 + FACE_X + 3];
            if ((lid >>> 24) == 0) lid = px[(FACE_Y + row) * 64 + FACE_X];
            lid |= 0xFF000000;
            for (int x = 4; x < 8; x++) px[lidY * 64 + x] = lid;
            px[eyeY * 64 + 4] = right[0];
            px[eyeY * 64 + 5] = right[1];
            px[eyeY * 64 + 6] = left[1];
            px[eyeY * 64 + 7] = left[0];
            return;
        }
    }

    /**
     * {white, iris} if face row {@code row} holds an eye at the {@code outer} and {@code inner}
     * columns: a pale, greyish pixel beside a coloured or dark one, in either order.
     */
    private static int[] eye(int[] px, int row, int outer, int inner) {
        int a = px[(FACE_Y + row) * 64 + FACE_X + outer], b = px[(FACE_Y + row) * 64 + FACE_X + inner];
        if ((a >>> 24) < 0x80 || (b >>> 24) < 0x80) return null;
        if (isWhite(a) && !isWhite(b)) return new int[]{a, b};
        if (isWhite(b) && !isWhite(a)) return new int[]{b, a};
        return null;
    }

    private static boolean isWhite(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        return min >= 200 && max - min <= 30;
    }
}
