package dev.gooseify.client.video;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;

/** Compares and copies blocks of samples, eight at a time inside a long. */
final class Pixels {
    static final VarHandle LONG = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    static final VarHandle INT = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);
    /** Every other byte: four samples with room above each. */
    static final long EVEN = 0x00ff00ff00ff00ffL;
    static final long ONES = 0x0001000100010001L;
    private static final long NOT_LOW = 0xfefefefefefefefeL;
    private static final long ABOVE = 0x0100010001000100L;
    private static final long SIGN = 0x8000800080008000L;
    private static final long REST = 0x7fff7fff7fff7fffL;
    private static final long HALVES = 0x0000ffff0000ffffL;
    private static final long TWO = 0x0000000100000001L;

    private Pixels() {
    }

    static long get(byte[] a, int at) {
        return (long) LONG.get(a, at);
    }

    /** The rounded-up mean of each pair of bytes. */
    static long mean(long a, long b) {
        return (a | b) - (((a ^ b) & NOT_LOW) >>> 1);
    }

    /** Four absolute differences of samples held in 16 bits each. */
    private static long apart(long a, long b) {
        long d = (a | ABOVE) - b, less = ~d >>> 8 & ONES;
        return ((d & EVEN) ^ (less << 8) - less) + less;
    }

    /** The sum of absolute differences; it gives up early, with too large an answer, once past the limit. */
    static int sad(byte[] a, int at, int stride, byte[] b, int bt, int bride, int w, int h, int limit) {
        int total = 0;
        for (int y = 0; y < h; y += 4) {
            long sum = 0;
            for (int x = 0; x < w; x += 8) {
                for (int r = 0; r < 4; r++) {
                    long p = get(a, at + r * stride + x), q = get(b, bt + r * bride + x);
                    sum += apart(p & EVEN, q & EVEN) + apart(p >>> 8 & EVEN, q >>> 8 & EVEN);
                }
            }
            total += (int) (sum * ONES >>> 48);
            if (total >= limit) return total;
            at += 4 * stride;
            bt += 4 * bride;
        }
        return total;
    }

    /** The larger of the sizes of neighbouring values, two of them in 32 bits each. */
    private static long larger(long v) {
        long u = v + SIGN, less = ~u >>> 15 & ONES, size = ((u & REST) ^ (less << 15) - less) + less;
        long x = size & HALVES, y = size >>> 16 & HALVES, d = (x | TWO << 16) - y, more = d >>> 16 & TWO;
        return y + (d & (more << 16) - more);
    }

    /**
     * Two 4x4 Hadamard-transformed differences side by side, halved: the left one's sum in the low 32 bits, the right one's in the high.
     * The other block is the mean of two, which may be the same one. The last butterfly is left out: |a+b| + |a-b| is twice the larger of them.
     */
    static long hadamard(byte[] a, int at, int stride, byte[] p, int pt, byte[] q, int qt, int bride) {
        long s0 = 0, s1 = 0, s2 = 0, s3 = 0, d0 = 0, d1 = 0, d2 = 0, d3 = 0;
        for (int r = 0; r < 4; r++) {
            long v = get(a, at + r * stride), m = mean(get(p, pt + r * bride), get(q, qt + r * bride));
            long e = (v & EVEN) - (m & EVEN), o = (v >>> 8 & EVEN) - (m >>> 8 & EVEN);
            switch (r) {
                case 0 -> { s0 = e + o; d0 = e - o; }
                case 1 -> { s1 = e + o; d1 = e - o; }
                case 2 -> { s2 = e + o; d2 = e - o; }
                default -> { s3 = e + o; d3 = e - o; }
            }
        }
        return four(s0, s1, s2, s3) + four(d0, d1, d2, d3);
    }

    private static long four(long a, long b, long c, long d) {
        long p = a + b, q = a - b, r = c + d, s = c - d;
        return larger(p + r) + larger(p - r) + larger(q + s) + larger(q - s);
    }

    /** The Hadamard-transformed difference from the mean of two blocks; w and h are 8 or 16. */
    static int satd(byte[] a, int at, int stride, byte[] p, int pt, byte[] q, int qt, int bride, int w, int h, int limit) {
        int total = 0;
        for (int y = 0; y < h; y += 4) {
            long sum = 0;
            for (int x = 0; x < w; x += 8) sum += hadamard(a, at + x, stride, p, pt + x, q, qt + x, bride);
            total += (int) sum + (int) (sum >>> 32);
            if (total >= limit) return total;
            at += 4 * stride;
            pt += 4 * bride;
            qt += 4 * bride;
        }
        return total;
    }

    static int satd(byte[] a, int at, int stride, byte[] p, int pt, int bride, int w, int h) {
        return satd(a, at, stride, p, pt, p, pt, bride, w, h, Integer.MAX_VALUE);
    }

    /** The sum of squared differences. */
    static int ssd(byte[] a, int at, int stride, byte[] b, int bt, int bride, int w, int h) {
        int total = 0;
        for (int y = 0; y < h; y++, at += stride, bt += bride)
            for (int x = 0; x < w; x++) {
                int d = (a[at + x] & 255) - (b[bt + x] & 255);
                total += d * d;
            }
        return total;
    }

    /** Copies the mean of two blocks; w is a multiple of 8. */
    static void mean(byte[] p, int pt, byte[] q, int qt, int stride, byte[] to, int tt, int ride, int w, int h) {
        for (int y = 0; y < h; y++, pt += stride, qt += stride, tt += ride)
            for (int x = 0; x < w; x += 8) LONG.set(to, tt + x, mean(get(p, pt + x), get(q, qt + x)));
    }

    static void copy(byte[] from, int at, int stride, byte[] to, int tt, int ride, int w, int h) {
        for (int y = 0; y < h; y++, at += stride, tt += ride)
            for (int x = 0; x < w; x += 8) LONG.set(to, tt + x, get(from, at + x));
    }
}
