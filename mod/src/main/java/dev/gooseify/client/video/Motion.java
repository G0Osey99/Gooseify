package dev.gooseify.client.video;

/** Looks for where a block came from: whole samples first, by plain differences, then halves and quarters, by transformed ones. */
final class Motion {
    /** The furthest a vector points down, in samples: later rows of the reference may not be there yet. See {@link #ROWS_AHEAD}. */
    private static final int DOWN = 120, UP = 480, SIDE = 1000;
    /** Rows of macroblocks of the reference that must be done below the one being coded. */
    static final int ROWS_AHEAD = 9;
    /** Bits for a vector's difference from the one expected, by its size in quarter samples. */
    private static final byte[] BITS = new byte[8192];
    private static final int[] HEX_X = {-2, -1, 1, 2, 1, -1}, HEX_Y = {0, -2, -2, 0, 2, 2};
    private static final int[] NEAR_X = {-1, 1, 0, 0, -1, 1, -1, 1}, NEAR_Y = {0, 0, -1, 1, -1, -1, 1, 1};

    static {
        for (int i = 0; i < BITS.length; i++) BITS[i] = (byte) (i == 0 ? 1 : 2 * (31 - Integer.numberOfLeadingZeros(i)) + 3);
    }

    private byte[] from;
    private int at, stride, px, py, w, h, wantX, wantY, lambda;
    private int left, right, up, down;
    private Frame ref;
    /** How many frames back the reference is, less one. */
    private int number;
    /** The best vector so far, in whole samples while searching for those and then in quarters, and its cost in 16ths. */
    int x, y, cost;
    /** Vectors tried by name, as many neighbours share theirs. */
    private final int[] tried = new int[16];
    private int count;

    /** Sets up a search for one block. The lambda is in 16ths. */
    void aim(Source s, int px, int py, int w, int h, Frame ref, int number, int want, int lambda) {
        this.number = number;
        from = s.y;
        stride = s.w;
        at = py * stride + px;
        this.px = px;
        this.py = py;
        this.w = w;
        this.h = h;
        this.ref = ref;
        this.lambda = lambda;
        wantX = (short) want;
        wantY = want >> 16;
        left = Math.max(-px - 24, -SIDE);
        right = Math.min(s.w - px + 8, SIDE);
        up = Math.max(-py - 24, -UP);
        down = Math.min(s.h - py + 8, DOWN - (py & 15));
        cost = Integer.MAX_VALUE;
        count = 0;
    }

    static int bits(int mv, int want) {
        return BITS[Math.min(Math.abs((short) mv - (short) want), 8191)] + BITS[Math.min(Math.abs((mv >> 16) - (want >> 16)), 8191)];
    }

    private int price(int qx, int qy) {
        return lambda * (BITS[Math.abs(qx - wantX) & 8191] + BITS[Math.abs(qy - wantY) & 8191]);
    }

    /** Tries a vector in quarter samples, at the nearest whole ones. */
    void tryOut(int mv) {
        int tx = Math.clamp((short) mv + 2 >> 2, left, right), ty = Math.clamp((mv >> 16) + 2 >> 2, up, down), spot = Frame.pack(tx, ty);
        for (int i = 0; i < count; i++) if (tried[i] == spot) return;
        tried[count++] = spot;
        whole(tx, ty);
    }

    /** The same movement over another number of frames. */
    static int scale(int mv, int by, int from) {
        return by == from ? mv : Frame.pack((short) mv * by / from, (mv >> 16) * by / from);
    }

    /** Tries the vectors of the blocks around, for this many frames. */
    void around(Frame f, int at, int width, boolean corner) {
        tryAt(f, at - 1);
        tryAt(f, at - f.grid);
        if (corner) tryAt(f, at - f.grid + width);
        tryAt(f, at - f.grid - 1);
    }

    private void tryAt(Frame f, int at) {
        if (f.ref[at] >= 0) tryOut(scale(f.mv[at], number + 1, f.ref[at] + 1));
    }

    /** Tries how the same place and those after it moved a frame ago: it may go on so. */
    void before(Frame f, int mx, int my) {
        int at = f.cell(mx, my);
        tryAt(f, at);
        tryAt(f, at + f.grid + 1);
        if (mx < f.mw - 1) tryAt(f, at + 2);
        if (my < f.mh - 1) tryAt(f, at + 2 * f.grid);
    }

    private boolean whole(int tx, int ty) {
        if (tx == x && ty == y && cost != Integer.MAX_VALUE || tx < left || tx > right || ty < up || ty > down) return false;
        int price = price(tx * 4, ty * 4);
        if (price >= cost) return false;
        int sad = Pixels.sad(from, at, stride, ref.y, ref.start + (py + ty) * ref.stride + px + tx, ref.stride, w, h, cost - price + 15 >> 4);
        int now = (sad << 4) + price;
        if (now >= cost) return false;
        cost = now;
        x = tx;
        y = ty;
        return true;
    }

    /** Walks downhill from the best so far: a hexagon while that helps, then the eight around. */
    void walk(int steps) {
        int found = hexagon(x, y, 0, 6);
        // After a step only the three points on its far side are new.
        for (int i = 1; i < steps && found >= 0; i++) {
            int next = hexagon(x, y, found + 5, 3);
            if (next < 0) break;
            found = next;
        }
        int cx = x, cy = y;
        for (int k = 0; k < 8; k++) whole(cx + NEAR_X[k], cy + NEAR_Y[k]);
    }

    /** Tries some of the six points around, clockwise from the one given; returns the best one's number, or -1 if none is better. */
    private int hexagon(int cx, int cy, int first, int count) {
        int found = -1;
        for (int k = first; k < first + count; k++) if (whole(cx + HEX_X[k % 6], cy + HEX_Y[k % 6])) found = k % 6;
        return found;
    }

    /** Tries points further and further out, for motion that nothing nearby hinted at. */
    void leap(int reach) {
        int cx = x, cy = y;
        for (int r = 4; r <= reach; r += r < 16 ? 4 : r / 4)
            for (int k = 0; k < 8; k++) whole(cx + NEAR_X[k] * r, cy + NEAR_Y[k] * r / 2);
    }

    /** Goes on to quarters around the best whole place and the vector expected. */
    void finish(int rounds) {
        x *= 4;
        y *= 4;
        cost = Integer.MAX_VALUE;
        int fx = x, fy = y;
        quarter(fx, fy);
        if (inside(wantX, wantY)) quarter(wantX, wantY);
        for (int step = 2; step > 0; step--) {
            int from = -1;
            for (int i = 0; i < rounds; i++) {
                int next = -1, cx = x, cy = y;
                // The way back needn't be tried again.
                for (int k = 0; k < 4; k++) if (k != from && quarter(cx + NEAR_X[k] * step, cy + NEAR_Y[k] * step)) next = k;
                if (next < 0) break;
                from = next ^ 1;
            }
        }
    }

    /** Starts from quarters that are known, rather than from a search. */
    void begin(int mv) {
        x = Math.clamp((short) mv, left * 4, right * 4);
        y = Math.clamp(mv >> 16, up * 4, down * 4);
        int tx = x, ty = y;
        x = Integer.MIN_VALUE;
        quarter(tx, ty);
    }

    void also(int mv) {
        if (inside((short) mv, mv >> 16)) quarter((short) mv, mv >> 16);
    }

    void polish(int step) {
        int cx = x, cy = y;
        for (int k = 0; k < 4; k++) quarter(cx + NEAR_X[k] * step, cy + NEAR_Y[k] * step);
    }

    boolean inside(int qx, int qy) {
        return qx >= left * 4 && qx <= right * 4 && qy >= up * 4 && qy <= down * 4;
    }

    private boolean quarter(int qx, int qy) {
        if (!inside(qx, qy) || qx == x && qy == y && cost != Integer.MAX_VALUE) return false;
        int price = price(qx, qy);
        if (price >= cost) return false;
        int now = (compare(qx, qy, cost - price + 15 >> 4) << 4) + price;
        if (now >= cost) return false;
        cost = now;
        x = qx;
        y = qy;
        return true;
    }

    private int compare(int qx, int qy, int limit) {
        int i = Between.one(qx & 3, qy & 3), j = Between.two(qx & 3, qy & 3), base = ref.start + (py + (qy >> 2)) * ref.stride + px + (qx >> 2);
        int a = base, b = base;
        if (i != j) {
            a += Between.shift(i, ref.stride);
            b += Between.shift(j, ref.stride);
        }
        return Pixels.satd(from, at, stride, Between.plane(ref, i), a, Between.plane(ref, j), b, ref.stride, w, h, limit);
    }

    int mv() {
        return Frame.pack(x, y);
    }
}
