package dev.gooseify.client.video;

/** Samples between samples (clause 8.4.2.2): the six-tap filter 1 -5 20 20 -5 1 for halves, and blends for chroma. */
final class Between {
    private Between() {
    }

    /**
     * Fills the half-sample planes from the rows given, which must be padded at the sides. The filter down needs three rows more than it fills,
     * so it runs three behind. The loops go over whole rows of shorts, as those are what the JIT turns into vector code.
     */
    static void fill(Frame f, int from, int to, boolean top, short[][] wide, short[] sums) {
        int n = f.stride, base = f.start - Frame.PAD;
        for (int r = from; r < to; r++) {
            short[] row = wide[5];
            widen(f.y, base + r * n, row, n);
            across(row, sums, n);
            narrow(sums, f.across, base + r * n, n);
        }
        int first = top ? from + 2 : from - 3;
        for (int i = 0; i < 5; i++) widen(f.y, base + (first - 2 + i) * n, wide[i], n);
        for (int r = first; r < to - 3; r++) {
            widen(f.y, base + (r + 3) * n, wide[5], n);
            down(wide[0], wide[1], wide[2], wide[3], wide[4], wide[5], sums, n);
            narrow(sums, f.down, base + r * n, n);
            middle(sums, f.middle, base + r * n, n);
            short[] spare = wide[0];
            System.arraycopy(wide, 1, wide, 0, 5);
            wide[5] = spare;
        }
    }

    private static void widen(byte[] from, int at, short[] to, int n) {
        for (int x = 0; x < n; x++) to[x] = (short) (from[at + x] & 255);
    }

    private static void across(short[] a, short[] to, int n) {
        for (int x = 2; x < n - 3; x++) to[x] = (short) (a[x - 2] + a[x + 3] + 20 * (a[x] + a[x + 1]) - 5 * (a[x - 1] + a[x + 2]));
    }

    private static void down(short[] a, short[] b, short[] c, short[] d, short[] e, short[] f, short[] to, int n) {
        for (int x = 0; x < n; x++) to[x] = (short) (a[x] + f[x] + 20 * (c[x] + d[x]) - 5 * (b[x] + e[x]));
    }

    private static void narrow(short[] from, byte[] to, int at, int n) {
        for (int x = 0; x < n; x++) to[at + x] = (byte) Math.max(0, Math.min(255, from[x] + 16 >> 5));
    }

    private static void middle(short[] a, byte[] to, int at, int n) {
        for (int x = 2; x < n - 3; x++)
            to[at + x] = (byte) Math.max(0, Math.min(255, a[x - 2] + a[x + 3] + 20 * (a[x] + a[x + 1]) - 5 * (a[x - 1] + a[x + 2]) + 512 >> 10));
    }

    /** The first plane to blend for a quarter-sample place, and the second below; each holds the plane, and whether it's a sample right or down. */
    private static final int[] ONE = {0, 0, 1, 0x10, 0, 1, 1, 1, 2, 2, 3, 0x12, 0x20, 0x21, 0x21, 0x21};
    private static final int[] TWO = {0, 1, 1, 1, 2, 2, 3, 0x12, 2, 3, 3, 3, 2, 2, 3, 0x12};

    static byte[] plane(Frame f, int which) {
        return switch (which & 3) {
            case 0 -> f.y;
            case 1 -> f.across;
            case 2 -> f.down;
            default -> f.middle;
        };
    }

    static int one(int fx, int fy) {
        return ONE[fy * 4 + fx];
    }

    static int two(int fx, int fy) {
        return TWO[fy * 4 + fx];
    }

    /** Where in its plane a block starts. */
    static int shift(int which, int stride) {
        return (which >> 4 & 1) + (which >> 5) * stride;
    }

    /** Copies out a luma block moved by a quarter-sample vector. */
    static void luma(Frame f, int px, int py, int mv, byte[] to, int at, int ride, int w, int h) {
        int x = (short) mv, y = mv >> 16, i = one(x & 3, y & 3), j = two(x & 3, y & 3), base = f.start + (py + (y >> 2)) * f.stride + px + (x >> 2);
        if (i == j) Pixels.copy(plane(f, i), base, f.stride, to, at, ride, w, h);
        else Pixels.mean(plane(f, i), base + shift(i, f.stride), plane(f, j), base + shift(j, f.stride), f.stride, to, at, ride, w, h);
    }

    /** The chroma for a luma block moved so: eighths of a sample, blended from the four around. Widths are 4 or 8; it always writes 8. */
    static void chroma(Frame f, byte[] from, int px, int py, int mv, byte[] to, int at, int ride, int h) {
        int x = (short) mv, y = mv >> 16, fx = x & 7, fy = y & 7, stride = f.cride, base = f.cstart + (py + (y >> 3)) * stride + px + (x >> 3);
        if ((fx | fy) == 0) {
            Pixels.copy(from, base, stride, to, at, ride, 8, h);
            return;
        }
        long a = (8 - fx) * (8 - fy), b = fx * (8 - fy), c = (8 - fx) * fy, d = fx * fy, half = 32 * Pixels.ONES;
        for (int r = 0; r < h; r++, base += stride, at += ride) {
            long p = Pixels.get(from, base), q = Pixels.get(from, base + 1), s = Pixels.get(from, base + stride), t = Pixels.get(from, base + stride + 1);
            long even = (p & Pixels.EVEN) * a + (q & Pixels.EVEN) * b + (s & Pixels.EVEN) * c + (t & Pixels.EVEN) * d + half;
            long odd = (p >>> 8 & Pixels.EVEN) * a + (q >>> 8 & Pixels.EVEN) * b + (s >>> 8 & Pixels.EVEN) * c + (t >>> 8 & Pixels.EVEN) * d + half;
            Pixels.LONG.set(to, at, even >>> 6 & Pixels.EVEN | (odd >>> 6 & Pixels.EVEN) << 8);
        }
    }
}
