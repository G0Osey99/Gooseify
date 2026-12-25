package dev.gooseify.client.video;

/**
 * Rounds transformed blocks to levels, weighing what each level brings against the bits it takes. Those are priced by the states the arithmetic
 * coder is in, so the choice follows what the footage is like.
 */
final class Rounding {
    /** The kinds of block, as {@link SliceWriter} numbers them. */
    static final int AC_16 = 1, LUMA = 2, AC_CHROMA = 4;
    /** What a squared error of one step is worth in bits, times 16: 0.39 Q^2 over a multiplier of 0.85 Q^2 / 16, as the two always go together. */
    private static final int WORTH = 118;
    /** The start of rounding up, in 64ths. */
    private static final int FROM = 32;

    private final int[] real = new int[16], level = new int[16];
    /** What the coder charges for each context, times two plus the bit, in 256ths of a bit. */
    private short[] price;

    /** Works out a frame's prices from the states of its contexts. */
    static void prices(byte[] states, short[] to) {
        for (int i = 0; i < Cabac.CONTEXTS; i++) {
            to[i * 2] = Cabac.COST[states[i]];
            to[i * 2 + 1] = Cabac.COST[states[i] ^ 1];
        }
    }

    void use(short[] prices) {
        price = prices;
    }

    /**
     * Rounds the block at {@code ct}, in raster order, and leaves there what the decoder will make of it. The levels go out in zigzag order. Returns
     * how many 256ths of a bit's worth they bring over what they cost, or 0 if none are left.
     */
    int block(int[] c, int ct, short[] out, int ot, int qp, int sort) {
        int first = sort == LUMA ? 0 : 1, last = -1, shift = 15 + qp / 6, add = FROM << shift - 6;
        int[] by = Transform.OUT[qp], back = Transform.BACK[qp];
        for (int i = first; i < 16; i++) {
            int size = Math.abs(c[ct + Transform.ZIGZAG[i]]) * by[i];
            real[i] = size >> shift - 8;
            level[i] = size + add >> shift;
            if (level[i] > 0) last = i;
        }
        int cut = last < 0 ? -1 : choose(first, last, sort);
        if (cut < 0 || gain <= 0) {
            for (int i = first; i < 16; i++) c[ct + i] = 0;
            return 0;
        }
        for (int i = first; i < 16; i++) {
            int at = ct + Transform.ZIGZAG[i], l = i <= cut ? level[i] : 0, s = c[at] >> 31;
            out[ot + i] = (short) ((l ^ s) - s);
            c[at] = (l * back[i] ^ s) - s;
        }
        return gain;
    }

    private int gain;

    /** Picks each level from the last down, and then where to stop. */
    private int choose(int first, int last, int sort) {
        int sig = SliceWriter.SIGNIFICANT[sort] - first, end = SliceWriter.LAST[sort] - first, sizes = SliceWriter.SIZE[sort], ones = 0, larger = 0;
        // What all from here on costs over leaving it out, if something before... the best stop so far, and its cost.
        int sum = 0, best = 0, cut = -1;
        for (int i = last; i >= first; i--) {
            int l = level[i], r = real[i], none = square(r);
            int zero = i < 15 ? price[(sig + i) * 2] : 0;
            if (l == 0) {
                sum += zero;
                continue;
            }
            int here = i < 15 ? price[(sig + i) * 2 + 1] : 0, at = sizes + (larger > 0 ? 0 : Math.min(4, 1 + ones));
            int two = sizes + 5 + Math.min(4, larger);
            int cost = here + bits(l, at, two) + square(r - (l << 8)) - none, less = l > 1 ? here + bits(l - 1, at, two) + square(r - (l - 1 << 8)) - none : zero;
            if (less < cost) {
                cost = less;
                level[i] = --l;
            }
            if (l == 0) {
                sum += cost;
                continue;
            }
            int on = i < 15 ? price[(end + i) * 2] : 0, stop = i < 15 ? price[(end + i) * 2 + 1] : 0;
            // Either this is the last level, or what follows is worth going on for.
            if (cut < 0 || stop < on + sum) {
                cut = i;
                sum = cost + stop;
            } else sum += cost + on;
            if (l == 1) ones++;
            else larger++;
        }
        gain = -sum;
        return cut;
    }

    /** What an error weighs, in 256ths of a bit. */
    private static int square(int e) {
        return (int) ((long) e * e * WORTH >> 12);
    }

    private int bits(int l, int at, int two) {
        if (l == 1) return price[at * 2] + 256;
        int more = Math.min(l - 2, 13), rest = l - 15;
        int all = 256 + price[at * 2 + 1] + more * price[two * 2 + 1];
        return rest < 0 ? all + price[two * 2] : all + 256 * (2 * (31 - Integer.numberOfLeadingZeros(rest + 1)) + 1);
    }
}
