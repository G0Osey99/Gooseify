package dev.gooseify.client.video;

import java.util.Arrays;

/** A frame as the decoder will see it, and all that was decided about its macroblocks. */
final class Frame {
    static final int SKIP = 0, WHOLE = 1, ROWS = 2, COLUMNS = 3, QUARTERS = 4, INTRA_16 = 5, INTRA_4 = 6;
    /** Samples kept beyond each edge, for motion that points outside. */
    static final int PAD = 32;
    /** The most frames to look back on. */
    static final int REFS = 2;
    /** Numbers kept for each macroblock: 16 luma blocks, 8 chroma ones, the luma DCs, and 4 DCs for each chroma. */
    static final int LEVELS = 16 * 24 + 16 + 8, LUMA_DC = 16 * 24, CHROMA_DC = LUMA_DC + 16;
    /** In {@link #coded}: 16 bits of luma, 4 of Cb, 4 of Cr, and these. */
    static final int LUMA_DC_BIT = 1 << 24, CB_DC_BIT = 1 << 25, CR_DC_BIT = 1 << 26;

    final int mw, mh, w, h, stride, cride, start, cstart;
    /** Whole samples, then those half a sample right, half a sample down, and both. */
    final byte[] y, across, down, middle;
    final byte[] u, v;
    /** The last row of each row of macroblocks before deblocking, which intra prediction goes by. */
    final byte[] lineY, lineU, lineV;

    final byte[] kind, qp, luma, chroma, mode16, modeC, modes;
    final int[] coded;
    private final int[] lastStep;
    final short[] levels;
    /** What each bit of each context costs; see {@link Rounding}. */
    final short[] prices = new short[Cabac.CONTEXTS * 2];
    /** Motion for each 8x8, in a grid with one more around it: y in the high half, x in the low. */
    final int grid;
    final int[] mv, mvd;
    /** Which reference: -1 for none, -2 for outside the picture. */
    final byte[] ref;

    Source source;
    Frame[] refs;
    /** Its number, the step its slice starts with, frames since the last key frame, and key frames so far. */
    int number, base, since, keys;
    boolean key, rowsDone;
    /** How many still need it. */
    int holds;

    /** Macroblocks finished in each row, and rows that later frames may use. */
    final Progress progress;

    Frame(int mw, int mh) {
        this.mw = mw;
        this.mh = mh;
        w = mw * 16;
        h = mh * 16;
        stride = w + 2 * PAD;
        cride = stride / 2;
        start = PAD * stride + PAD;
        cstart = PAD / 2 * cride + PAD / 2;
        y = new byte[stride * (h + 2 * PAD)];
        across = new byte[y.length];
        down = new byte[y.length];
        middle = new byte[y.length];
        u = new byte[y.length / 4];
        v = new byte[y.length / 4];
        lineY = new byte[w * mh];
        lineU = new byte[w / 2 * mh];
        lineV = new byte[w / 2 * mh];
        int count = mw * mh;
        kind = new byte[count];
        qp = new byte[count];
        luma = new byte[count];
        chroma = new byte[count];
        mode16 = new byte[count];
        modeC = new byte[count];
        modes = new byte[count * 16];
        coded = new int[count];
        lastStep = new int[mh];
        levels = new short[count * LEVELS];
        grid = mw * 2 + 2;
        mv = new int[grid * (mh * 2 + 1)];
        mvd = new int[mv.length];
        ref = new byte[mv.length];
        Arrays.fill(ref, (byte) -2);
        progress = new Progress(mh);
    }

    int cell(int mx, int my) {
        return (my * 2 + 1) * grid + mx * 2 + 1;
    }

    static int pack(int x, int y) {
        return y << 16 | x & 0xffff;
    }

    /** Gives macroblocks without levels the step of the last one that has some, as the decoder does. The row above must be done. */
    void settle(int my) {
        int step = my == 0 ? base : lastStep[my - 1];
        for (int mb = my * mw; mb < my * mw + mw; mb++) {
            if (kind[mb] != INTRA_16 && luma[mb] == 0 && chroma[mb] == 0) qp[mb] = (byte) step;
            else step = qp[mb];
        }
        lastStep[my] = step;
    }

    /** Rows of samples that no later deblocking changes, once this many rows of macroblocks are done. */
    private int settled(int rows) {
        return rows == 0 ? 0 : rows == mh ? h : rows * 16 - 3;
    }

    /** Pads a deblocked row and works out the samples between. Rows are done in order. */
    void finish(int row, short[][] wide, short[] sums) {
        int from = settled(row), to = settled(row + 1);
        for (int r = from; r < to; r++) sides(y, start + r * stride, w, PAD);
        int cf = row == 0 ? 0 : row * 8 - 1, ct = row == mh - 1 ? h / 2 : row * 8 + 7;
        for (int r = cf; r < ct; r++) {
            sides(u, cstart + r * cride, w / 2, PAD / 2);
            sides(v, cstart + r * cride, w / 2, PAD / 2);
        }
        if (row == 0) {
            for (int r = 1; r <= PAD; r++) System.arraycopy(y, start - PAD, y, start - PAD - r * stride, stride);
            for (int r = 1; r <= PAD / 2; r++) {
                System.arraycopy(u, cstart - PAD / 2, u, cstart - PAD / 2 - r * cride, cride);
                System.arraycopy(v, cstart - PAD / 2, v, cstart - PAD / 2 - r * cride, cride);
            }
            from = -PAD;
        }
        if (row == mh - 1) {
            int last = start - PAD + (h - 1) * stride, clast = cstart - PAD / 2 + (h / 2 - 1) * cride;
            for (int r = 1; r <= PAD; r++) System.arraycopy(y, last, y, last + r * stride, stride);
            for (int r = 1; r <= PAD / 2; r++) {
                System.arraycopy(u, clast, u, clast + r * cride, cride);
                System.arraycopy(v, clast, v, clast + r * cride, cride);
            }
            to = h + PAD;
        }
        Between.fill(this, from, to, row == 0, wide, sums);
    }

    private static void sides(byte[] plane, int at, int width, int pad) {
        Arrays.fill(plane, at - pad, at, plane[at]);
        Arrays.fill(plane, at + width, at + width + pad, plane[at + width - 1]);
    }
}
