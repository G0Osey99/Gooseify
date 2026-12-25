package dev.gooseify.client.video;

/** Writes a frame's macroblocks out as one slice (clause 7.3.5), each part in its arithmetic-coded form (clause 9.3). */
final class SliceWriter {
    /** Where each kind of block has its contexts: 16x16 DC and AC, 4x4, chroma DC and AC. */
    private static final int[] FLAG = {85, 89, 93, 97, 101};
    static final int[] SIGNIFICANT = {105, 120, 134, 149, 152}, LAST = {166, 181, 195, 210, 213}, SIZE = {227, 237, 247, 257, 266};

    final Cabac out = new Cabac();
    private Frame f;
    private int mb, mx, my, qp;
    private boolean left, up, intra, changed;

    /** Writes all of a frame after the slice header given, as its rows get done. */
    void write(Frame frame, byte[] head, int length) {
        f = frame;
        qp = f.base;
        changed = false;
        out.begin(head, length, f.key, f.base);
        for (my = 0; my < f.mh; my++) {
            f.progress.await(my, f.mw);
            for (mx = 0; mx < f.mw; mx++) {
                mb = my * f.mw + mx;
                left = mx > 0;
                up = my > 0;
                macroblock();
                out.end(mb == f.mw * f.mh - 1);
            }
        }
    }

    /** What a macroblock would take, in 256ths of a bit, by the frame's prices. */
    int count(Frame frame, int x, int y) {
        f = frame;
        mx = x;
        my = y;
        mb = y * f.mw + x;
        left = x > 0;
        up = y > 0;
        qp = f.qp[mb];
        out.count(f.prices);
        macroblock();
        return out.spent;
    }

    private void macroblock() {
        int kind = f.kind[mb], a = mb - 1, b = mb - f.mw;
        intra = kind >= Frame.INTRA_16;
        if (!f.key) {
            out.bit(11 + (left && f.kind[a] != Frame.SKIP ? 1 : 0) + (up && f.kind[b] != Frame.SKIP ? 1 : 0), kind == Frame.SKIP ? 1 : 0);
            if (kind == Frame.SKIP) {
                changed = false;
                return;
            }
            out.bit(14, intra ? 1 : 0);
            if (intra) intraKind(kind, 17, 17);
            else {
                out.bit(15, kind == Frame.ROWS || kind == Frame.COLUMNS ? 1 : 0);
                if (kind == Frame.ROWS || kind == Frame.COLUMNS) out.bit(17, kind == Frame.ROWS ? 1 : 0);
                else out.bit(16, kind == Frame.QUARTERS ? 1 : 0);
            }
        } else intraKind(kind, 3 + (left && f.kind[a] != Frame.INTRA_4 ? 1 : 0) + (up && f.kind[b] != Frame.INTRA_4 ? 1 : 0), 5);
        if (kind == Frame.INTRA_4) modes();
        if (intra) chromaMode();
        else vectors(kind);
        if (kind != Frame.INTRA_16) pattern();
        if (kind == Frame.INTRA_16 || f.luma[mb] != 0 || f.chroma[mb] != 0) {
            step();
            levels(kind);
        } else changed = false;
    }

    /** {@code at} is the context for the first bin, {@code more} one before those for the others. */
    private void intraKind(int kind, int at, int more) {
        out.bit(at, kind == Frame.INTRA_16 ? 1 : 0);
        if (kind != Frame.INTRA_16) return;
        out.notPcm();
        int chroma = f.chroma[mb], mode = f.mode16[mb];
        boolean key = more == 5;
        out.bit(more + 1, f.luma[mb] != 0 ? 1 : 0);
        out.bit(more + 2, chroma != 0 ? 1 : 0);
        if (chroma != 0) out.bit(key ? more + 3 : more + 2, chroma >> 1);
        out.bit(key ? more + 4 : more + 3, mode >> 1);
        out.bit(key ? more + 5 : more + 3, mode & 1);
    }

    private void modes() {
        for (int b : Attempt.ORDER) {
            int x = b & 3, y = b >> 2, mode = f.modes[mb * 16 + b], likely = Intra.DC;
            if ((x > 0 || left) && (y > 0 || up))
                likely = Math.min(f.modes[x > 0 ? mb * 16 + b - 1 : (mb - 1) * 16 + b + 3], f.modes[y > 0 ? mb * 16 + b - 4 : (mb - f.mw) * 16 + b + 12]);
            out.bit(68, mode == likely ? 1 : 0);
            if (mode == likely) continue;
            int rest = mode > likely ? mode - 1 : mode;
            for (int i = 0; i < 3; i++) out.bit(69, rest >> i & 1);
        }
    }

    private void chromaMode() {
        int mode = f.modeC[mb];
        out.bit(64 + (left && f.modeC[mb - 1] != 0 ? 1 : 0) + (up && f.modeC[mb - f.mw] != 0 ? 1 : 0), mode > 0 ? 1 : 0);
        if (mode == 0) return;
        out.bit(67, mode > 1 ? 1 : 0);
        if (mode > 1) out.bit(67, mode > 2 ? 1 : 0);
    }

    private void vectors(int kind) {
        int cell = f.cell(mx, my), parts = kind == Frame.WHOLE ? 1 : kind == Frame.QUARTERS ? 4 : 2;
        if (kind == Frame.QUARTERS) for (int i = 0; i < 4; i++) out.bit(21, 1);
        if (f.refs.length > 1) for (int i = 0; i < parts; i++) reference(cell + (kind == Frame.ROWS ? i * f.grid : (i >> 1) * f.grid + (i & 1)));
        for (int i = 0; i < parts; i++) {
            int at = cell + (kind == Frame.ROWS ? i * f.grid : (i >> 1) * f.grid + (i & 1)), a = f.mvd[at - 1], b = f.mvd[at - f.grid], d = f.mvd[at];
            difference(40, (short) d, Math.abs((short) a) + Math.abs((short) b));
            difference(47, d >> 16, Math.abs(a >> 16) + Math.abs(b >> 16));
        }
    }

    /** Which reference a part uses. The context goes by whether those around use any but the last; skipped ones never do. */
    private void reference(int at) {
        int r = f.ref[at];
        out.bit(54 + (f.ref[at - 1] > 0 ? 1 : 0) + (f.ref[at - f.grid] > 0 ? 2 : 0), r > 0 ? 1 : 0);
        for (int i = 1; i <= r; i++) out.bit(i == 1 ? 58 : 59, r > i ? 1 : 0);
    }

    private void difference(int at, int d, int around) {
        int size = Math.abs(d);
        out.bit(at + (around < 3 ? 0 : around > 32 ? 2 : 1), size > 0 ? 1 : 0);
        if (size == 0) return;
        for (int i = 1; i < 9; i++) {
            out.bit(at + Math.min(i + 2, 6), size > i ? 1 : 0);
            if (size == i) break;
        }
        if (size >= 9) golomb(size - 9, 3);
        out.even(d < 0 ? 1 : 0);
    }

    /** What's left of a large number: Exp-Golomb of order k, in even bits. */
    private void golomb(int v, int k) {
        while (v >= 1 << k) {
            out.even(1);
            v -= 1 << k++;
        }
        out.even(0);
        while (k-- > 0) out.even(v >> k & 1);
    }

    /** Which 8x8 blocks have levels, and whether chroma does. */
    private void pattern() {
        int own = f.luma[mb], a = left ? f.luma[mb - 1] : 15, b = up ? f.luma[mb - f.mw] : 15;
        for (int i = 0; i < 4; i++) {
            int before = (i & 1) != 0 ? own >> i - 1 : a >> i + 1, above = i > 1 ? own >> i - 2 : b >> i + 2;
            out.bit(73 + (1 - (before & 1)) + 2 * (1 - (above & 1)), own >> i & 1);
        }
        int c = f.chroma[mb], ca = left ? f.chroma[mb - 1] : 0, cb = up ? f.chroma[mb - f.mw] : 0;
        out.bit(77 + (ca > 0 ? 1 : 0) + (cb > 0 ? 2 : 0), c > 0 ? 1 : 0);
        if (c > 0) out.bit(81 + (ca > 1 ? 1 : 0) + (cb > 1 ? 2 : 0), c - 1);
    }

    private void step() {
        int d = f.qp[mb] - qp, v = d > 0 ? 2 * d - 1 : -2 * d;
        qp = f.qp[mb];
        for (int i = 0; i <= v; i++) out.bit(i == 0 ? 60 + (changed ? 1 : 0) : i == 1 ? 62 : 63, i < v ? 1 : 0);
        changed = d != 0;
    }

    private void levels(int kind) {
        int own = f.coded[mb], a = left ? f.coded[mb - 1] : intra ? -1 : 0, b = up ? f.coded[mb - f.mw] : intra ? -1 : 0, base = mb * Frame.LEVELS;
        if (kind == Frame.INTRA_16) block(0, base + Frame.LUMA_DC, 0, 16, own >> 24 & 1, (a >> 24 & 1) + 2 * (b >> 24 & 1));
        for (int i = 0; i < 16; i++) {
            if ((f.luma[mb] >> (i >> 2) & 1) == 0) continue;
            int at = Attempt.ORDER[i], x = at & 3, y = at >> 2;
            int before = x > 0 ? own >> at - 1 : a >> at + 3, above = y > 0 ? own >> at - 4 : b >> at + 12;
            block(kind == Frame.INTRA_16 ? 1 : 2, base + at * 16, kind == Frame.INTRA_16 ? 1 : 0, 16, own >> at & 1, (before & 1) + 2 * (above & 1));
        }
        if (f.chroma[mb] == 0) return;
        for (int p = 0; p < 2; p++) block(3, base + Frame.CHROMA_DC + p * 4, 0, 4, own >> 25 + p & 1, (a >> 25 + p & 1) + 2 * (b >> 25 + p & 1));
        if (f.chroma[mb] == 1) return;
        for (int i = 16; i < 24; i++) {
            int before = (i & 1) != 0 ? own >> i - 1 : a >> i + 1, above = (i & 2) != 0 ? own >> i - 2 : b >> i + 2;
            block(4, base + i * 16, 1, 16, own >> i & 1, (before & 1) + 2 * (above & 1));
        }
    }

    /** One block's levels: whether there are any, where they are, and from the last back to the first how large. */
    private void block(int sort, int at, int first, int end, int any, int around) {
        out.bit(FLAG[sort] + around, any);
        if (any == 0) return;
        short[] levels = f.levels;
        int last = end - 1, count = 0;
        while (levels[at + last] == 0) last--;
        for (int i = first; i < end - 1; i++) {
            int k = sort == 3 ? Math.min(i, 2) : i - first, some = levels[at + i] != 0 ? 1 : 0;
            out.bit(SIGNIFICANT[sort] + k, some);
            if (some == 0) continue;
            out.bit(LAST[sort] + k, i == last ? 1 : 0);
            if (i == last) break;
        }
        int ones = 0, larger = 0;
        for (int i = last; i >= first; i--) {
            int v = levels[at + i];
            if (v == 0) continue;
            int size = Math.abs(v) - 1;
            out.bit(SIZE[sort] + (larger > 0 ? 0 : Math.min(4, 1 + ones)), size > 0 ? 1 : 0);
            if (size == 0) ones++;
            else {
                int k = SIZE[sort] + 5 + Math.min(sort == 3 ? 3 : 4, larger);
                for (int j = 1; j < 14; j++) {
                    out.bit(k, size > j ? 1 : 0);
                    if (size == j) break;
                }
                if (size >= 14) golomb(size - 14, 0);
                larger++;
            }
            out.even(v < 0 ? 1 : 0);
        }
    }
}
