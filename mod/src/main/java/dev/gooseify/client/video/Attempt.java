package dev.gooseify.client.video;

import java.util.Arrays;

/** One way of coding a macroblock, with what the decoder would make of it. */
final class Attempt {
    static final int RIDE = Intra.RIDE;
    /** Where the rebuilt blocks start, with a row above and some room before. */
    static final int AT = RIDE + 8;
    /** The 4x4 blocks in coding order, as rows times four plus columns. */
    static final int[] ORDER = {0, 1, 4, 5, 2, 3, 6, 7, 8, 9, 12, 13, 10, 11, 14, 15};
    /** Those that have samples up on the right by the time they're coded, not counting the top row. */
    private static final int HAS_RIGHT = 1 << 4 | 1 << 6 | 1 << 8 | 1 << 9 | 1 << 10 | 1 << 12 | 1 << 14;
    /** Rounding of the DCs that are transformed twice, in 64ths. */
    private static final int ROUND_INTRA = 21, ROUND_INTER = 14;
    /** What levels must bring, in 256ths of a bit, to be worth telling that an 8x8 or a whole macroblock has some. */
    private static final int WORTH_QUARTER = 384, WORTH_ANY = 768;

    final byte[] rec = new byte[RIDE * 18], recU = new byte[RIDE * 10], recV = new byte[RIDE * 10];
    final short[] levels = new short[Frame.LEVELS];
    final byte[] modes = new byte[16];
    final int[] mv = new int[4], ref = new int[4];
    int kind, coded, luma, chroma, mode16, modeC;

    private Source s;
    private int src, srcC, qp, qpc;
    private final Rounding rounding;
    private final int[] c = new int[256], dc = new int[16], edge = new int[48];
    private final byte[] modes4 = new byte[4 * 48], twice = new byte[4 * 8];

    Attempt(Rounding rounding) {
        this.rounding = rounding;
    }

    /** Fetches the samples around: the row above as it was before deblocking, the column before from the frame, which isn't deblocked yet. */
    void start(Frame f, int mx, int my, int step) {
        s = f.source;
        qp = step;
        qpc = Transform.chroma(step);
        int px = mx * 16, py = my * 16, y = f.start + py * f.stride + px - 1, u = f.cstart + py / 2 * f.cride + px / 2 - 1;
        src = py * s.w + px;
        srcC = py / 2 * s.w / 2 + px / 2;
        if (mx > 0) {
            for (int r = 0; r < 16; r++) rec[AT - 1 + r * RIDE] = f.y[y + r * f.stride];
            for (int r = 0; r < 8; r++) {
                recU[AT - 1 + r * RIDE] = f.u[u + r * f.cride];
                recV[AT - 1 + r * RIDE] = f.v[u + r * f.cride];
            }
        }
        if (my == 0) return;
        int l = (my - 1) * f.w + px, k = (my - 1) * f.w / 2 + px / 2, more = mx > 0 ? 1 : 0;
        System.arraycopy(f.lineY, l - more, rec, AT - RIDE - more, 16 + more + (mx < f.mw - 1 ? 4 : 0));
        System.arraycopy(f.lineU, k - more, recU, AT - RIDE - more, 8 + more);
        System.arraycopy(f.lineV, k - more, recV, AT - RIDE - more, 8 + more);
    }

    /** Takes a prediction as it is. */
    void skip(byte[] y, byte[] u, byte[] v, int vector) {
        kind = Frame.SKIP;
        coded = luma = chroma = 0;
        Arrays.fill(mv, vector);
        Arrays.fill(ref, 0);
        Pixels.copy(y, 0, 16, rec, AT, RIDE, 16, 16);
        Pixels.copy(u, 0, 8, recU, AT, RIDE, 8, 8);
        Pixels.copy(v, 0, 8, recV, AT, RIDE, 8, 8);
    }

    /** Whether a prediction is so good that no level would be left. */
    boolean nothingLeft(byte[] y, byte[] u, byte[] v) {
        for (int b = 0; b < 16; b++) {
            int px = (b & 3) * 4, py = (b >> 2) * 4;
            Transform.forward(s.y, src + py * s.w + px, s.w, y, py * 16 + px, 16, c, 0);
            if (rounding.block(c, 0, levels, b * 16, qp, Rounding.LUMA) > 0) return false;
        }
        coded = 0;
        chroma(u, v, ROUND_INTER);
        return chroma == 0;
    }

    /** Codes what a prediction from other frames misses. */
    void inter(byte[] y, byte[] u, byte[] v) {
        coded = 0;
        int bits = 0, all = 0;
        for (int q = 0; q < 4; q++) {
            int worth = 0, some = 0;
            for (int k = 0; k < 4; k++) {
                int b = ORDER[q * 4 + k], px = (b & 3) * 4, py = (b >> 2) * 4;
                Transform.forward(s.y, src + py * s.w + px, s.w, y, py * 16 + px, 16, c, b * 16);
                int left = rounding.block(c, b * 16, levels, b * 16, qp, Rounding.LUMA);
                worth += left;
                if (left > 0) some |= 1 << b;
            }
            if (worth > WORTH_QUARTER) {
                bits |= some;
                all += worth;
            }
        }
        if (all < WORTH_ANY) bits = 0;
        for (int b = 0; b < 16; b++) {
            int px = (b & 3) * 4, py = (b >> 2) * 4, at = AT + py * RIDE + px;
            if ((bits >> b & 1) != 0) Transform.inverse(c, b * 16, y, py * 16 + px, 16, rec, at, RIDE);
            else for (int r = 0; r < 4; r++) Pixels.INT.set(rec, at + r * RIDE, (int) Pixels.INT.get(y, (py + r) * 16 + px));
        }
        coded = bits;
        luma = quarters(bits);
        chroma(u, v, ROUND_INTER);
    }

    /** Codes what a 16x16 prediction from around misses. */
    void intra16(byte[] y, int mode) {
        kind = Frame.INTRA_16;
        mode16 = mode;
        int bits = 0;
        for (int b = 0; b < 16; b++) {
            int px = (b & 3) * 4, py = (b >> 2) * 4;
            Transform.forward(s.y, src + py * s.w + px, s.w, y, py * 16 + px, 16, c, b * 16);
            dc[b] = c[b * 16];
            if (rounding.block(c, b * 16, levels, b * 16, qp, Rounding.AC_16) > 0) bits |= 1 << b;
        }
        coded = bits;
        if (Transform.dc16(dc, levels, Frame.LUMA_DC, qp, ROUND_INTRA)) coded |= Frame.LUMA_DC_BIT;
        else Arrays.fill(dc, 0);
        luma = bits == 0 ? 0 : 15;
        for (int b = 0; b < 16; b++) {
            int px = (b & 3) * 4, py = (b >> 2) * 4;
            c[b * 16] = dc[b];
            Transform.inverse(c, b * 16, y, py * 16 + px, 16, rec, AT + py * RIDE + px, RIDE);
        }
    }

    /** Codes it as sixteen 4x4 blocks, each with its own mode. Gives up and returns false once that costs more than the limit, in 16ths. */
    boolean intra4(Frame f, int mx, int my, int lambda, int limit) {
        boolean left = mx > 0, up = my > 0;
        int mb = my * f.mw + mx, total = lambda * Coder.FOURS, bits = 0;
        for (int b : ORDER) {
            int bx = b & 3, by = b >> 2, at = AT + by * 4 * RIDE + bx * 4, from = src + by * 4 * s.w + bx * 4;
            boolean l = bx > 0 || left, u = by > 0 || up, r = by == 0 ? up && (bx < 3 || mx < f.mw - 1) : (HAS_RIGHT >> b & 1) != 0;
            // The mode the decoder expects from the blocks before and above.
            int likely = Intra.DC;
            if (l && u) likely = Math.min(bx > 0 ? modes[b - 1] : f.modes[(mb - 1) * 16 + b + 3], by > 0 ? modes[b - 4] : f.modes[(mb - f.mw) * 16 + b + 12]);
            Intra.around(rec, at, r, edge);
            int flat = Intra.dc4(edge, l, u);
            for (int y = 0; y < 4; y++) {
                long four = (int) Pixels.INT.get(s.y, from + y * s.w) & 0xffffffffL;
                Pixels.LONG.set(twice, y * 8, four | four << 32);
            }
            int mode = 0, least = Integer.MAX_VALUE;
            for (int m = 0; m < 9; m++) if (fits(m, l, u)) Intra.four(m, edge, flat, modes4, m * 4, 48);
            for (int m = 0; m < 9; m += 2) {
                boolean one = fits(m, l, u), two = m < 8 && fits(m + 1, l, u);
                if (!one && !two) continue;
                long both = Pixels.hadamard(twice, 0, 8, modes4, m * 4, modes4, m * 4, 48);
                int a = ((int) both << 4) + lambda * (m == likely ? 1 : 4), d = ((int) (both >>> 32) << 4) + lambda * (m + 1 == likely ? 1 : 4);
                if (one && a < least) {
                    least = a;
                    mode = m;
                }
                if (two && d < least) {
                    least = d;
                    mode = m + 1;
                }
            }
            total += least;
            if (total >= limit) return false;
            modes[b] = (byte) mode;
            Transform.forward(s.y, from, s.w, modes4, mode * 4, 48, c, 0);
            if (rounding.block(c, 0, levels, b * 16, qp, Rounding.LUMA) > 0) {
                bits |= 1 << b;
                Transform.inverse(c, 0, modes4, mode * 4, 48, rec, at, RIDE);
            } else for (int y = 0; y < 4; y++) Pixels.INT.set(rec, at + y * RIDE, (int) Pixels.INT.get(modes4, mode * 4 + y * 48));
        }
        kind = Frame.INTRA_4;
        coded = bits;
        luma = quarters(bits);
        return true;
    }

    private static boolean fits(int mode, boolean l, boolean u) {
        return switch (mode) {
            case 0, 3, 7 -> u;
            case 1, 8 -> l;
            case 2 -> true;
            default -> l && u;
        };
    }

    /** One bit for each 8x8 that has a coded 4x4 in it. */
    private static int quarters(int bits) {
        return ((bits & 0x0033) != 0 ? 1 : 0) | ((bits & 0x00cc) != 0 ? 2 : 0) | ((bits & 0x3300) != 0 ? 4 : 0) | ((bits & 0xcc00) != 0 ? 8 : 0);
    }

    /** Predicts chroma from around in the best of its modes, which it numbers in its own way: DC, left, up, plane. */
    void chromaIntra(byte[] u, byte[] v, boolean left, boolean up, int lambda) {
        int least = Integer.MAX_VALUE;
        for (int mode = 0; mode < 4; mode++) {
            if (mode == 1 && !left || mode == 2 && !up || mode == 3 && !(left && up)) continue;
            around(mode, left, up, u, v);
            int cost = (Pixels.satd(s.u, srcC, s.w / 2, u, 0, 8, 8, 8) + Pixels.satd(s.v, srcC, s.w / 2, v, 0, 8, 8, 8) << 4) + lambda * (mode == 0 ? 1 : 3);
            if (cost < least) {
                least = cost;
                modeC = mode;
            }
        }
        around(modeC, left, up, u, v);
        chroma(u, v, ROUND_INTRA);
    }

    private void around(int mode, boolean left, boolean up, byte[] u, byte[] v) {
        if (mode == 0) {
            Intra.chromaDc(recU, AT, left, up, u, 0, 8);
            Intra.chromaDc(recV, AT, left, up, v, 0, 8);
        } else {
            int same = mode == 1 ? Intra.LEFT : mode == 2 ? Intra.UP : Intra.PLANE;
            Intra.block(same, recU, AT, 8, left, up, u, 0, 8);
            Intra.block(same, recV, AT, 8, left, up, v, 0, 8);
        }
    }

    /** Codes what the chroma prediction misses. */
    private void chroma(byte[] u, byte[] v, int round) {
        int a = chroma(s.u, u, recU, 16, Frame.CHROMA_DC, round), b = chroma(s.v, v, recV, 20, Frame.CHROMA_DC + 4, round);
        if ((a & 1) != 0) coded |= Frame.CB_DC_BIT;
        if ((b & 1) != 0) coded |= Frame.CR_DC_BIT;
        chroma = ((a | b) & 2) != 0 ? 2 : ((a | b) & 1) != 0 ? 1 : 0;
    }

    private int chroma(byte[] from, byte[] p, byte[] to, int first, int dcAt, int round) {
        int any = 0;
        for (int b = 0; b < 4; b++) {
            int x = (b & 1) * 4, y = (b >> 1) * 4;
            Transform.forward(from, srcC + y * s.w / 2 + x, s.w / 2, p, y * 8 + x, 8, c, b * 16);
            dc[b] = c[b * 16];
            if (rounding.block(c, b * 16, levels, (first + b) * 16, qpc, Rounding.AC_CHROMA) > 0) {
                coded |= 1 << first + b;
                any |= 2;
            }
        }
        if (Transform.dcChroma(dc, levels, dcAt, qpc, round)) any |= 1;
        else Arrays.fill(dc, 0, 4, 0);
        for (int b = 0; b < 4; b++) {
            int x = (b & 1) * 4, y = (b >> 1) * 4;
            c[b * 16] = dc[b];
            if (any == 0) for (int r = 0; r < 4; r++) Pixels.INT.set(to, AT + (y + r) * RIDE + x, (int) Pixels.INT.get(p, (y + r) * 8 + x));
            else Transform.inverse(c, b * 16, p, y * 8 + x, 8, to, AT + y * RIDE + x, RIDE);
        }
        return any;
    }

    /** The squared error it leaves. */
    int error() {
        int colour = Pixels.ssd(s.u, srcC, s.w / 2, recU, AT, RIDE, 8, 8) + Pixels.ssd(s.v, srcC, s.w / 2, recV, AT, RIDE, 8, 8);
        return Pixels.ssd(s.y, src, s.w, rec, AT, RIDE, 16, 16) + colour;
    }

    /** Puts it in the frame, but for the samples. */
    void tell(Frame f, int mx, int my) {
        int mb = my * f.mw + mx;
        f.kind[mb] = (byte) kind;
        f.qp[mb] = (byte) qp;
        f.coded[mb] = coded;
        f.luma[mb] = (byte) luma;
        f.chroma[mb] = (byte) chroma;
        f.mode16[mb] = (byte) mode16;
        f.modeC[mb] = (byte) (kind >= Frame.INTRA_16 ? modeC : 0);
        if (kind == Frame.INTRA_4) System.arraycopy(modes, 0, f.modes, mb * 16, 16);
        else Arrays.fill(f.modes, mb * 16, mb * 16 + 16, (byte) Intra.DC);
        if (coded != 0) System.arraycopy(levels, 0, f.levels, mb * Frame.LEVELS, Frame.LEVELS);
        Vectors.set(f, f.cell(mx, my), this);
    }

    void show(Frame f, int mx, int my) {
        int y = f.start + my * 16 * f.stride + mx * 16, u = f.cstart + my * 8 * f.cride + mx * 8;
        Pixels.copy(rec, AT, RIDE, f.y, y, f.stride, 16, 16);
        Pixels.copy(recU, AT, RIDE, f.u, u, f.cride, 8, 8);
        Pixels.copy(recV, AT, RIDE, f.v, u, f.cride, 8, 8);
        System.arraycopy(rec, AT + 15 * RIDE, f.lineY, my * f.w + mx * 16, 16);
        System.arraycopy(recU, AT + 7 * RIDE, f.lineU, my * f.w / 2 + mx * 8, 8);
        System.arraycopy(recV, AT + 7 * RIDE, f.lineV, my * f.w / 2 + mx * 8, 8);
    }
}
