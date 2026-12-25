package dev.gooseify.client.video;

import java.util.Arrays;

/** Decides how to code each macroblock. One for each thread, as it holds the working space. */
final class Coder {
    /** About how many bits more it takes to say that a macroblock is in halves, in quarters, or in 4x4 blocks from the same frame. */
    static final int HALVES = 5, QUARTERS = 12, FOURS = 6;
    /** What motion must leave, in bits' worth, before it's worth trying more: prediction from the same frame, smaller parts, and a look further afield. */
    private static final int TRY_INTRA = 60, TRY_PARTS = 80, TRY_FURTHER = 300;
    /** The multiplier for each step against transformed differences, in 16ths; and what a unit of squared error is worth, in 65536ths of a bit. */
    static final int[] LAMBDA = new int[52], WORTH = new int[52];

    static {
        for (int qp = 0; qp < 52; qp++) {
            LAMBDA[qp] = (int) Math.max(1, Math.round(16 * 0.7 * Math.pow(2, (qp - 12) / 6.0)));
            WORTH[qp] = (int) Math.round(65536 / 0.64 * Math.pow(2, (12 - qp) / 3.0));
        }
    }

    private final Rounding rounding = new Rounding();
    /** Counts what an attempt would take, by the frame's prices. */
    private final SliceWriter count = new SliceWriter();
    private final Motion motion = new Motion();
    private final byte[] pred = new byte[16 * 16], predU = new byte[8 * 8], predV = new byte[8 * 8], flat = new byte[16 * 16], part = new byte[4 * 8];
    private final int[] mvs = new int[4], refs = new int[4], best = new int[4], bestRefs = new int[4], whole = new int[Frame.REFS], costs = new int[Frame.REFS];
    private Attempt now = new Attempt(rounding), kept = new Attempt(rounding);

    private Frame f;
    private Source s;
    private int mx, my, px, py, cell, lambda, kind, mode16;
    private boolean left, up;

    void code(Frame frame, int x, int y, int qp) {
        f = frame;
        s = f.source;
        rounding.use(f.prices);
        mx = x;
        my = y;
        px = x * 16;
        py = y * 16;
        cell = f.cell(x, y);
        lambda = LAMBDA[qp];
        left = x > 0;
        up = y > 0;
        now.start(f, x, y, qp);
        if (f.key) {
            intra(intra16());
            now.tell(f, mx, my);
        } else {
            kept.start(f, x, y, qp);
            inter(WORTH[qp]);
        }
        now.show(f, x, y);
    }

    /** Finds the best 16x16 mode, leaves its prediction in {@link #flat}, and returns its cost. */
    private int intra16() {
        int least = Integer.MAX_VALUE;
        for (int mode = 0; mode < 4; mode++) {
            if (mode == Intra.UP && !up || mode == Intra.LEFT && !left || mode == Intra.PLANE && !(up && left)) continue;
            Intra.block(mode, now.rec, Attempt.AT, 16, left, up, pred, 0, 16);
            int cost = (Pixels.satd(s.y, py * s.w + px, s.w, pred, 0, 16, 16, 16) << 4) + lambda * 4;
            if (cost < least) {
                least = cost;
                mode16 = mode;
                System.arraycopy(pred, 0, flat, 0, 256);
            }
        }
        return least;
    }

    /** Codes it from what's around it in the same frame: as 4x4 blocks, or as one if those cost more than {@code cost16}. */
    private void intra(int cost16) {
        if (!now.intra4(f, mx, my, lambda, cost16)) now.intra16(flat, mode16);
        now.chromaIntra(predU, predV, left, up, lambda);
    }

    private void inter(int worth) {
        int skip = Vectors.skip(f, cell);
        motion.aim(s, px, py, 16, 16, f.refs[0], 0, 0, lambda);
        // A vector that points too far out can't be had without coding it.
        boolean may = motion.inside((short) skip, skip >> 16);
        if (may) {
            predict(0, skip);
            if (now.nothingLeft(pred, predU, predV)) {
                now.skip(pred, predU, predV, skip);
                now.tell(f, mx, my);
                return;
            }
        }
        long least = Long.MAX_VALUE;
        if (may) {
            now.skip(pred, predU, predV, skip);
            least = weigh(worth);
            keep();
        }
        int cost = search();
        now.kind = kind;
        System.arraycopy(mvs, 0, now.mv, 0, 4);
        System.arraycopy(refs, 0, now.ref, 0, 4);
        predictParts();
        now.inter(pred, predU, predV);
        if (kind == Frame.WHOLE && now.luma == 0 && now.chroma == 0 && mvs[0] == skip && refs[0] == 0) now.kind = Frame.SKIP;
        long cost1 = weigh(worth);
        boolean told = true;
        if (cost1 < least) {
            least = cost1;
            keep();
        } else told = false;
        if (cost > lambda * TRY_INTRA) {
            int within = intra16();
            if (within < cost + (cost >> 2) + lambda * TRY_INTRA) {
                intra(within);
                long cost2 = weigh(worth);
                if (cost2 < least) return;
                told = false;
            }
        }
        keep();
        if (!told) now.tell(f, mx, my);
    }

    private void keep() {
        Attempt a = now;
        now = kept;
        kept = a;
    }

    /** What an attempt costs: its error, and the bits it takes, in 256ths of one. */
    private long weigh(int worth) {
        now.tell(f, mx, my);
        return ((long) now.error() * worth >> 8) + count.count(f, mx, my);
    }

    /** Finds where it came from, in one piece or in parts. Leaves that in the fields and returns its cost. */
    private int search() {
        int cost = Integer.MAX_VALUE, rough = Integer.MAX_VALUE;
        for (int r = 0; r < f.refs.length; r++) {
            int want = Vectors.expect(f, cell, Frame.WHOLE, 0, r), first = lambda * r * 2 + lambda;
            motion.aim(s, px, py, 16, 16, f.refs[r], r, want, lambda);
            motion.tryOut(want);
            motion.tryOut(0);
            motion.around(f, cell, 2, true);
            motion.before(f.refs[0], mx, my);
            if (r > 0) motion.tryOut(Motion.scale(whole[0], r + 1, 1));
            motion.walk(16);
            if (motion.cost > lambda * TRY_FURTHER) {
                motion.leap(64);
                motion.walk(16);
            }
            rough = Math.min(rough, motion.cost);
            if (motion.cost > rough + (rough >> 1)) {
                whole[r] = Frame.pack(motion.x * 4, motion.y * 4);
                costs[r] = Integer.MAX_VALUE;
                continue;
            }
            motion.finish(2);
            whole[r] = motion.mv();
            costs[r] = motion.cost + first;
            if (costs[r] < cost) {
                cost = costs[r];
                refs[0] = r;
            }
        }
        kind = Frame.WHOLE;
        Arrays.fill(mvs, whole[refs[0]]);
        Arrays.fill(refs, refs[0]);
        return cost > lambda * TRY_PARTS ? split(cost) : cost;
    }

    /** Tries it as four 8x8 blocks, and as two halves put together from those. Returns the least cost. */
    private int split(int cost) {
        int four = lambda * QUARTERS;
        for (int b = 0; b < 4; b++) {
            int least = Integer.MAX_VALUE;
            for (int r = 0; r < f.refs.length; r++) {
                // A frame that was much worse for the whole seldom has a good quarter.
                if (costs[r] > cost + (cost >> 2)) continue;
                int want = Vectors.expect(f, cell, Frame.QUARTERS, b, r);
                motion.aim(s, px + (b & 1) * 8, py + (b >> 1) * 8, 8, 8, f.refs[r], r, want, lambda);
                motion.tryOut(whole[r]);
                motion.tryOut(want);
                motion.around(f, cell + (b >> 1) * f.grid + (b & 1), 1, b != 3);
                motion.walk(4);
                motion.finish(2);
                int c = motion.cost + lambda * r * 2;
                if (c < least) {
                    least = c;
                    best[b] = motion.mv();
                    bestRefs[b] = r;
                }
            }
            four += least;
            Vectors.set(f, cell, b, best[b], bestRefs[b]);
        }
        int one = mvs[0], oneRef = refs[0];
        if (four < cost) {
            cost = four;
            kind = Frame.QUARTERS;
            System.arraycopy(best, 0, mvs, 0, 4);
            System.arraycopy(bestRefs, 0, refs, 0, 4);
        }
        for (int way = Frame.ROWS; way <= Frame.COLUMNS; way++) {
            boolean rows = way == Frame.ROWS;
            int two = lambda * HALVES, first = 0, firstRef = 0;
            for (int p = 0; p < 2; p++) {
                int i = rows ? p * 2 : p, j = rows ? p * 2 + 1 : p + 2, least = Integer.MAX_VALUE, mv = 0, ref = 0;
                for (int r = 0; r < f.refs.length; r++) {
                    if (r != bestRefs[i] && r != bestRefs[j]) continue;
                    int want = Vectors.expect(f, cell, way, p, r);
                    motion.aim(s, px + (rows ? 0 : p * 8), py + (rows ? p * 8 : 0), rows ? 16 : 8, rows ? 8 : 16, f.refs[r], r, want, lambda);
                    motion.begin(r == bestRefs[i] ? best[i] : best[j]);
                    if (r == bestRefs[j]) motion.also(best[j]);
                    if (r == oneRef) motion.also(one);
                    motion.also(want);
                    motion.polish(2);
                    motion.polish(1);
                    int c = motion.cost + lambda * r * 2;
                    if (c < least) {
                        least = c;
                        mv = motion.mv();
                        ref = r;
                    }
                }
                two += least;
                if (two >= cost) break;
                Vectors.set(f, cell, i, mv, ref);
                Vectors.set(f, cell, j, mv, ref);
                if (p == 0) {
                    first = mv;
                    firstRef = ref;
                } else {
                    cost = two;
                    kind = way;
                    for (int b = 0; b < 4; b++) {
                        boolean second = (rows ? b >> 1 : b & 1) == 1;
                        mvs[b] = second ? mv : first;
                        refs[b] = second ? ref : firstRef;
                    }
                }
            }
        }
        return cost;
    }

    /** Predicts all of it by one vector. */
    private void predict(int r, int mv) {
        Frame ref = f.refs[r];
        Between.luma(ref, px, py, mv, pred, 0, 16, 16, 16);
        Between.chroma(ref, ref.u, px / 2, py / 2, mv, predU, 0, 8, 8);
        Between.chroma(ref, ref.v, px / 2, py / 2, mv, predV, 0, 8, 8);
    }

    private void predictParts() {
        if (kind == Frame.WHOLE) {
            predict(refs[0], mvs[0]);
            return;
        }
        for (int b = 0; b < 4; b++) {
            int x = (b & 1) * 8, y = (b >> 1) * 8;
            Frame ref = f.refs[refs[b]];
            Between.luma(ref, px + x, py + y, mvs[b], pred, y * 16 + x, 16, 8, 8);
            chroma(ref, ref.u, x / 2, y / 2, mvs[b], predU);
            chroma(ref, ref.v, x / 2, y / 2, mvs[b], predV);
        }
    }

    private void chroma(Frame ref, byte[] plane, int x, int y, int mv, byte[] to) {
        Between.chroma(ref, plane, px / 2 + x, py / 2 + y, mv, part, 0, 8, 4);
        for (int r = 0; r < 4; r++) Pixels.INT.set(to, (y + r) * 8 + x, (int) Pixels.INT.get(part, r * 8));
    }
}
