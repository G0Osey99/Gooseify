package dev.gooseify.client.video;

/** Works out the vectors the decoder expects from the blocks around (clause 8.4.1), as only the difference is written. */
final class Vectors {
    private Vectors() {
    }

    static void set(Frame f, int cell, int b, int mv, int ref) {
        int at = cell + (b >> 1) * f.grid + (b & 1);
        f.mv[at] = mv;
        f.ref[at] = (byte) ref;
    }

    /** Sets all four, and how far they are from those expected. */
    static void set(Frame f, int cell, Attempt a) {
        boolean intra = a.kind >= Frame.INTRA_16;
        for (int b = 0; b < 4; b++) set(f, cell, b, intra ? 0 : a.mv[b], intra ? -1 : a.ref[b]);
        int parts = a.kind == Frame.SKIP || intra ? 0 : a.kind == Frame.WHOLE ? 1 : a.kind == Frame.QUARTERS ? 4 : 2;
        if (parts == 0) f.mvd[cell] = f.mvd[cell + 1] = f.mvd[cell + f.grid] = f.mvd[cell + f.grid + 1] = 0;
        for (int p = 0; p < parts; p++) {
            int b = a.kind == Frame.ROWS ? p * 2 : p, want = expect(f, cell, a.kind, p, a.ref[b]);
            int d = Frame.pack((short) a.mv[b] - (short) want, (a.mv[b] >> 16) - (want >> 16));
            for (int q = 0; q < 4; q++) {
                int part = parts == 1 ? 0 : parts == 4 ? q : a.kind == Frame.ROWS ? q >> 1 : q & 1;
                if (part == p) f.mvd[cell + (q >> 1) * f.grid + (q & 1)] = d;
            }
        }
    }

    /** For a whole macroblock, a half or a quarter. Halves take after the neighbour beside them, if that uses the same reference. */
    static int expect(Frame f, int cell, int kind, int part, int ref) {
        if (kind == Frame.WHOLE) return around(f, cell, 2, true, ref);
        if (kind == Frame.QUARTERS) return around(f, cell + (part >> 1) * f.grid + (part & 1), 1, part != 3, ref);
        if (kind == Frame.ROWS) {
            int at = cell + part * f.grid, beside = part == 0 ? at - f.grid : at - 1;
            return f.ref[beside] == ref ? f.mv[beside] : around(f, at, 2, part == 0, ref);
        }
        int corner = f.ref[cell - f.grid + 2] != -2 ? cell - f.grid + 2 : cell - f.grid, beside = part == 0 ? cell - 1 : corner;
        return f.ref[beside] == ref ? f.mv[beside] : around(f, cell + part, 1, true, ref);
    }

    /** The middle one of three neighbours, or the only one with the same reference. {@code corner} says whether the one up on the right is known. */
    private static int around(Frame f, int at, int width, boolean corner, int ref) {
        int a = at - 1, b = at - f.grid, c = corner && f.ref[b + width] != -2 ? b + width : b - 1;
        int ra = f.ref[a], rb = f.ref[b], rc = f.ref[c];
        if (rb == -2 && rc == -2 && ra != -2) return ra >= 0 ? f.mv[a] : 0;
        int same = (ra == ref ? 1 : 0) + (rb == ref ? 1 : 0) + (rc == ref ? 1 : 0);
        if (same == 1) return f.mv[ra == ref ? a : rb == ref ? b : c];
        int va = ra >= 0 ? f.mv[a] : 0, vb = rb >= 0 ? f.mv[b] : 0, vc = rc >= 0 ? f.mv[c] : 0;
        return Frame.pack(middle((short) va, (short) vb, (short) vc), middle(va >> 16, vb >> 16, vc >> 16));
    }

    private static int middle(int a, int b, int c) {
        return Math.max(Math.min(a, b), Math.min(Math.max(a, b), c));
    }

    /** The vector a skipped macroblock has: none if either neighbour stands still. */
    static int skip(Frame f, int cell) {
        int a = cell - 1, b = cell - f.grid;
        if (f.ref[a] == -2 || f.ref[b] == -2 || f.ref[a] == 0 && f.mv[a] == 0 || f.ref[b] == 0 && f.mv[b] == 0) return 0;
        return around(f, cell, 2, true, 0);
    }
}
