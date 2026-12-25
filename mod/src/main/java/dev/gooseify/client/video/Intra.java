package dev.gooseify.client.video;

import java.util.Arrays;

/** Predicts blocks from the samples around them (clause 8.3). The working blocks have rows of 32, with those samples before and above. */
final class Intra {
    static final int RIDE = 32;
    static final int UP = 0, LEFT = 1, DC = 2, PLANE = 3;
    /** 4x4: each mode's sixteen samples, as places in what {@link #around} works out. */
    private static final byte[] PLACES = new byte[9 * 16];
    private static final int PAIR = 16, THREE = 32;

    static {
        for (int mode = 0; mode < 9; mode++) for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) PLACES[mode * 16 + y * 4 + x] = (byte) place(mode, x, y);
    }

    private Intra() {
    }

    /** The edge runs from the lowest sample on the left (1), round the corner (5), to the last above on the right (13), and repeats its ends. */
    private static int place(int mode, int x, int y) {
        int corner = 5, a = corner + 1, i = corner - 1;
        switch (mode) {
            case 0: return a + x;
            case 1: return i - y;
            case 3: return THREE + a + x + y + 1;
            case 4: return THREE + corner + x - y;
            case 5: {
                int z = 2 * x - y, at = x - (y >> 1);
                return z >= 0 ? (z & 1) == 0 ? PAIR + corner + at : THREE + corner + at : z == -1 ? THREE + corner : THREE + i - y + 2;
            }
            case 6: {
                int z = 2 * y - x, at = y - (x >> 1);
                return z >= 0 ? (z & 1) == 0 ? PAIR + i - at : THREE + i - at + 1 : z == -1 ? THREE + corner : THREE + a + x - 2;
            }
            case 7: return (y & 1) == 0 ? PAIR + a + x + (y >> 1) : THREE + a + x + (y >> 1) + 1;
            case 8: {
                int z = x + 2 * y, at = y + (x >> 1);
                return z > 5 ? 1 : (z & 1) == 0 ? PAIR + i - at - 1 : THREE + i - at - 1;
            }
            default: return 0;
        }
    }

    /**
     * Reads the edge of a 4x4 block and blends neighbours along it: single ones, pairs from 16 on (each with the next) and threes from 32 on (about the
     * middle one). Without samples up on the right, the last one above stands in.
     */
    static void around(byte[] rec, int at, boolean right, int[] e) {
        for (int k = 0; k < 4; k++) e[4 - k] = rec[at - 1 + k * RIDE] & 255;
        for (int k = 0; k < 5; k++) e[5 + k] = rec[at - RIDE - 1 + k] & 255;
        for (int k = 5; k < 9; k++) e[5 + k] = right ? rec[at - RIDE - 1 + k] & 255 : e[9];
        e[0] = e[1];
        e[14] = e[13];
        for (int k = 1; k < 14; k++) {
            e[PAIR + k] = e[k] + e[k + 1] + 1 >> 1;
            e[THREE + k] = e[k - 1] + 2 * e[k] + e[k + 1] + 2 >> 2;
        }
    }

    static int dc4(int[] e, boolean left, boolean up) {
        int l = e[1] + e[2] + e[3] + e[4], u = e[6] + e[7] + e[8] + e[9];
        return left && up ? l + u + 4 >> 3 : left ? l + 2 >> 2 : up ? u + 2 >> 2 : 128;
    }

    static void four(int mode, int[] e, int dc, byte[] to, int at, int ride) {
        if (mode == DC) {
            for (int y = 0; y < 4; y++, at += ride) Pixels.INT.set(to, at, dc * 0x01010101);
            return;
        }
        for (int y = 0, i = mode * 16; y < 4; y++, at += ride, i += 4)
            Pixels.INT.set(to, at, e[PLACES[i]] | e[PLACES[i + 1]] << 8 | e[PLACES[i + 2]] << 16 | e[PLACES[i + 3]] << 24);
    }

    /** A 16x16 luma block or an 8x8 chroma one, but for DC in chroma. */
    static void block(int mode, byte[] rec, int at, int size, boolean left, boolean up, byte[] to, int tt, int ride) {
        switch (mode) {
            case UP -> {
                for (int y = 0; y < size; y++) System.arraycopy(rec, at - RIDE, to, tt + y * ride, size);
            }
            case LEFT -> {
                for (int y = 0; y < size; y++) Arrays.fill(to, tt + y * ride, tt + y * ride + size, rec[at - 1 + y * RIDE]);
            }
            case DC -> {
                int sum = 0;
                for (int k = 0; k < size; k++) sum += (left ? rec[at - 1 + k * RIDE] & 255 : 0) + (up ? rec[at - RIDE + k] & 255 : 0);
                int dc = left && up ? sum + size >> (size == 16 ? 5 : 4) : left || up ? sum + size / 2 >> (size == 16 ? 4 : 3) : 128;
                for (int y = 0; y < size; y++) Arrays.fill(to, tt + y * ride, tt + y * ride + size, (byte) dc);
            }
            default -> {
                int half = size / 2, h = 0, v = 0;
                for (int k = 1; k <= half; k++) {
                    h += k * ((rec[at - RIDE + half - 1 + k] & 255) - (rec[at - RIDE + half - 1 - k] & 255));
                    v += k * ((rec[at - 1 + (half - 1 + k) * RIDE] & 255) - (rec[at - 1 + (half - 1 - k) * RIDE] & 255));
                }
                int b = size == 16 ? 5 * h + 32 >> 6 : 34 * h + 32 >> 6, c = size == 16 ? 5 * v + 32 >> 6 : 34 * v + 32 >> 6;
                int a = 16 * ((rec[at - 1 + (size - 1) * RIDE] & 255) + (rec[at - RIDE + size - 1] & 255));
                for (int y = 0; y < size; y++)
                    for (int x = 0; x < size; x++) to[tt + y * ride + x] = (byte) Math.clamp(a + b * (x - half + 1) + c * (y - half + 1) + 16 >> 5, 0, 255);
            }
        }
    }

    /** Chroma's DC goes by each 4x4: the corner ones that touch one edge only use that one if they can. */
    static void chromaDc(byte[] rec, int at, boolean left, boolean up, byte[] to, int tt, int ride) {
        for (int b = 0; b < 4; b++) {
            int x = (b & 1) * 4, y = (b >> 1) * 4, l = 0, u = 0;
            for (int k = 0; k < 4; k++) {
                if (left) l += rec[at - 1 + (y + k) * RIDE] & 255;
                if (up) u += rec[at - RIDE + x + k] & 255;
            }
            boolean useUp = up && !(b == 2 && left), useLeft = left && !(b == 1 && up);
            int dc = useUp && useLeft ? l + u + 4 >> 3 : useLeft ? l + 2 >> 2 : useUp ? u + 2 >> 2 : 128;
            for (int k = 0; k < 4; k++) Pixels.INT.set(to, tt + (y + k) * ride + x, dc * 0x01010101);
        }
    }
}
