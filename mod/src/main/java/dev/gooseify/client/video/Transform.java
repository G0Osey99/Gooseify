package dev.gooseify.client.video;

/** The 4x4 transform of H.264 and its rounding to levels (clause 8.5). */
final class Transform {
    /** The zigzag: where each level goes in its block. */
    static final int[] ZIGZAG = {0, 1, 4, 8, 5, 2, 3, 6, 9, 12, 13, 10, 7, 11, 14, 15};
    /** normAdjust4x4 for the corners, the middles and the rest. */
    private static final int[][] NORM = {{10, 16, 13}, {11, 18, 14}, {13, 20, 16}, {14, 23, 18}, {16, 25, 20}, {18, 29, 23}};
    /** Chroma's step for each luma step from 30 on. */
    private static final int[] CHROMA = {29, 30, 31, 32, 32, 33, 34, 34, 35, 35, 36, 36, 37, 37, 37, 38, 38, 38, 39, 39, 39, 39};
    /** For each step, in zigzag order: what a coefficient is multiplied by going out, and a level coming back. */
    static final int[][] OUT = new int[52][16], BACK = new int[52][16];

    static {
        for (int qp = 0; qp < 52; qp++)
            for (int i = 0; i < 16; i++) {
                int at = ZIGZAG[i], odd = (at & 1) + (at >> 2 & 1), norm = NORM[qp % 6][odd == 0 ? 0 : odd == 2 ? 1 : 2];
                // The forward transform's rows have lengths 4 and 10, not 1, which this takes out again.
                double scale = odd == 0 ? 1 : odd == 2 ? 16 / 25.0 : 4 / 5.0;
                OUT[qp][i] = (int) Math.round((1 << 17) * scale / norm);
                BACK[qp][i] = norm << qp / 6;
            }
    }

    private Transform() {
    }

    static int chroma(int qp) {
        return qp < 30 ? qp : CHROMA[qp - 30];
    }

    /** Transforms the difference between two blocks. */
    static void forward(byte[] a, int at, int stride, byte[] p, int pt, int pride, int[] c, int ct) {
        for (int i = 0; i < 4; i++, at += stride, pt += pride) {
            int d0 = (a[at] & 255) - (p[pt] & 255), d1 = (a[at + 1] & 255) - (p[pt + 1] & 255);
            int d2 = (a[at + 2] & 255) - (p[pt + 2] & 255), d3 = (a[at + 3] & 255) - (p[pt + 3] & 255);
            int s = d0 + d3, t = d0 - d3, m = d1 + d2, n = d1 - d2, o = ct + i * 4;
            c[o] = s + m;
            c[o + 1] = 2 * t + n;
            c[o + 2] = s - m;
            c[o + 3] = t - 2 * n;
        }
        for (int i = ct; i < ct + 4; i++) {
            int s = c[i] + c[i + 12], t = c[i] - c[i + 12], m = c[i + 4] + c[i + 8], n = c[i + 4] - c[i + 8];
            c[i] = s + m;
            c[i + 4] = 2 * t + n;
            c[i + 8] = s - m;
            c[i + 12] = t - 2 * n;
        }
    }

    /** Undoes it onto a prediction. */
    static void inverse(int[] c, int ct, byte[] p, int pt, int pride, byte[] to, int tt, int ride) {
        for (int i = ct; i < ct + 16; i += 4) {
            int e = c[i] + c[i + 2], f = c[i] - c[i + 2], g = (c[i + 1] >> 1) - c[i + 3], h = c[i + 1] + (c[i + 3] >> 1);
            c[i] = e + h;
            c[i + 1] = f + g;
            c[i + 2] = f - g;
            c[i + 3] = e - h;
        }
        for (int x = 0; x < 4; x++) {
            int i = ct + x, a = pt + x, b = tt + x;
            int e = c[i] + c[i + 8] + 32, f = c[i] - c[i + 8] + 32, g = (c[i + 4] >> 1) - c[i + 12], h = c[i + 4] + (c[i + 12] >> 1);
            to[b] = clip((p[a] & 255) + (e + h >> 6));
            to[b + ride] = clip((p[a + pride] & 255) + (f + g >> 6));
            to[b + 2 * ride] = clip((p[a + 2 * pride] & 255) + (f - g >> 6));
            to[b + 3 * ride] = clip((p[a + 3 * pride] & 255) + (e - h >> 6));
        }
    }

    private static byte clip(int v) {
        return (byte) ((v & ~255) == 0 ? v : ~v >> 31);
    }

    /** The luma DCs of a 16x16 prediction, in raster order: transformed once more, rounded, and turned back. Returns whether any is left. */
    static boolean dc16(int[] d, short[] out, int ot, int qp, int round) {
        hadamard(d);
        int shift = 16 + qp / 6, add = round << shift - 6, by = OUT[qp][0], any = 0;
        for (int i = 0; i < 16; i++) {
            int v = d[ZIGZAG[i]] >> 1, level = Math.abs(v) * by + add >> shift, s = v >> 31;
            any |= level;
            out[ot + i] = (short) ((level ^ s) - s);
            d[ZIGZAG[i]] = (level ^ s) - s;
        }
        if (any == 0) return false;
        hadamard(d);
        int back = BACK[qp % 6][0] * 16, by6 = qp / 6;
        for (int i = 0; i < 16; i++) d[i] = by6 >= 6 ? d[i] * back << by6 - 6 : d[i] * back + (1 << 5 - by6) >> 6 - by6;
        return true;
    }

    private static void hadamard(int[] d) {
        for (int i = 0; i < 16; i += 4) {
            int a = d[i] + d[i + 1], b = d[i] - d[i + 1], c = d[i + 2] + d[i + 3], e = d[i + 2] - d[i + 3];
            d[i] = a + c;
            d[i + 1] = a - c;
            d[i + 2] = b - e;
            d[i + 3] = b + e;
        }
        for (int i = 0; i < 4; i++) {
            int a = d[i] + d[i + 4], b = d[i] - d[i + 4], c = d[i + 8] + d[i + 12], e = d[i + 8] - d[i + 12];
            d[i] = a + c;
            d[i + 4] = a - c;
            d[i + 8] = b - e;
            d[i + 12] = b + e;
        }
    }

    /** The same for the four DCs of a chroma block. */
    static boolean dcChroma(int[] d, short[] out, int ot, int qp, int round) {
        int a = d[0] + d[1], b = d[0] - d[1], c = d[2] + d[3], e = d[2] - d[3];
        d[0] = a + c;
        d[1] = b + e;
        d[2] = a - c;
        d[3] = b - e;
        int shift = 16 + qp / 6, add = round << shift - 6, by = OUT[qp][0], any = 0;
        for (int i = 0; i < 4; i++) {
            int level = Math.abs(d[i]) * by + add >> shift, s = d[i] >> 31;
            any |= level;
            out[ot + i] = (short) ((level ^ s) - s);
            d[i] = (level ^ s) - s;
        }
        if (any == 0) return false;
        a = d[0] + d[1];
        b = d[0] - d[1];
        c = d[2] + d[3];
        e = d[2] - d[3];
        int back = BACK[qp % 6][0] * 16;
        d[0] = (a + c) * back << qp / 6 >> 5;
        d[1] = (b + e) * back << qp / 6 >> 5;
        d[2] = (a - c) * back << qp / 6 >> 5;
        d[3] = (b - e) * back << qp / 6 >> 5;
        return true;
    }
}
