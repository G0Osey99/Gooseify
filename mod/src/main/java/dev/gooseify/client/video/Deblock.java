package dev.gooseify.client.video;

/** Smooths the edges between blocks (clause 8.7), as the decoder will. */
final class Deblock {
    /** Table 8-16: how large a step across an edge, and beside it, may be and still be taken for an artefact. */
    private static final int[] ALPHA = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 4, 4, 5, 6, 7, 8, 9, 10, 12, 13,
                    15, 17, 20, 22, 25, 28, 32, 36, 40, 45, 50, 56, 63, 71, 80, 90, 101, 113, 127, 144, 162, 182, 203, 226, 255, 255};
    private static final int[] BETA = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4,
                    6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13, 14, 14, 15, 15, 16, 16, 17, 17, 18, 18};
    /** Table 8-17: the most a sample may change, for strengths 1 to 3. */
    private static final int[][] MOST = {
            {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1,
                    1, 1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 4, 4, 4, 5, 6, 6, 7, 8, 9, 10, 11, 13},
            {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 1,
                    1, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 4, 4, 5, 5, 6, 7, 8, 8, 10, 11, 12, 13, 15, 17},
            {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 1, 1, 1, 1, 1,
                    1, 2, 2, 2, 2, 3, 3, 3, 4, 4, 4, 5, 6, 6, 7, 8, 9, 10, 11, 13, 14, 16, 18, 20, 23, 25}};

    private Deblock() {
    }

    /** Does a row of macroblocks; the one above must be done. */
    static void row(Frame f, int my) {
        for (int mx = 0; mx < f.mw; mx++) {
            int mb = my * f.mw + mx, y = f.start + my * 16 * f.stride + mx * 16, c = f.cstart + my * 8 * f.cride + mx * 8;
            for (int e = 0; e < 4; e++) if (e > 0 || mx > 0) edge(f, mb, mb - (e == 0 ? 1 : 0), e, true, f.cell(mx, my), y + e * 4, c + e * 2);
            for (int e = 0; e < 4; e++) if (e > 0 || my > 0) edge(f, mb, mb - (e == 0 ? f.mw : 0), e, false, f.cell(mx, my), y + e * 4 * f.stride, c + e * 2 * f.cride);
        }
    }

    /** One edge right across a macroblock: {@code e} counts from its left or top. */
    private static void edge(Frame f, int mb, int other, int e, boolean upright, int cell, int y, int c) {
        int strengths;
        if (f.kind[mb] >= Frame.INTRA_16 || f.kind[other] >= Frame.INTRA_16) strengths = e == 0 ? 0x4444 : 0x3333;
        else {
            strengths = 0;
            int here = f.coded[mb], there = f.coded[other];
            for (int k = 0; k < 4; k++) {
                int q = upright ? k * 4 + e : e * 4 + k, p = e > 0 ? upright ? q - 1 : q - 4 : upright ? q + 3 : q + 12;
                int s = ((here >> q | there >> p) & 1) != 0 ? 2 : 0;
                if (s == 0 && (e & 1) == 0) {
                    int at = upright ? cell + (k >> 1) * f.grid + (e >> 1) : cell + (e >> 1) * f.grid + (k >> 1), beside = at - (upright ? 1 : f.grid);
                    s = f.ref[at] != f.ref[beside] || apart(f.mv[at], f.mv[beside]) ? 1 : 0;
                }
                strengths |= s << k * 4;
            }
            if (strengths == 0) return;
        }
        int across = upright ? 1 : f.stride, along = upright ? f.stride : 1, qp = f.qp[mb] + f.qp[other] + 1 >> 1;
        if (ALPHA[qp] != 0) for (int k = 0; k < 4; k++) if ((strengths >> k * 4 & 15) != 0) luma(f.y, y + k * 4 * along, across, along, qp, strengths >> k * 4 & 15);
        if ((e & 1) != 0) return;
        across = upright ? 1 : f.cride;
        along = upright ? f.cride : 1;
        qp = Transform.chroma(f.qp[mb]) + Transform.chroma(f.qp[other]) + 1 >> 1;
        if (ALPHA[qp] == 0) return;
        for (int k = 0; k < 4; k++) {
            int s = strengths >> k * 4 & 15;
            if (s == 0) continue;
            chroma(f.u, c + k * 2 * along, across, along, qp, s);
            chroma(f.v, c + k * 2 * along, across, along, qp, s);
        }
    }

    /** Whether two vectors are a whole sample or more apart. */
    private static boolean apart(int a, int b) {
        return a != b && (Math.abs((short) a - (short) b) >= 4 || Math.abs((a >> 16) - (b >> 16)) >= 4);
    }

    private static void luma(byte[] s, int at, int n, int along, int qp, int strength) {
        int alpha = ALPHA[qp], beta = BETA[qp], most = strength < 4 ? MOST[strength - 1][qp] : 0;
        for (int i = 0; i < 4; i++, at += along) {
            int p0 = s[at - n] & 255, p1 = s[at - 2 * n] & 255, q0 = s[at] & 255, q1 = s[at + n] & 255;
            if (Math.abs(p0 - q0) >= alpha || Math.abs(p1 - p0) >= beta || Math.abs(q1 - q0) >= beta) continue;
            int p2 = s[at - 3 * n] & 255, q2 = s[at + 2 * n] & 255;
            boolean p = Math.abs(p2 - p0) < beta, q = Math.abs(q2 - q0) < beta;
            if (strength < 4) {
                int limit = most + (p ? 1 : 0) + (q ? 1 : 0), d = Math.clamp((q0 - p0) * 4 + p1 - q1 + 4 >> 3, -limit, limit);
                s[at - n] = clip(p0 + d);
                s[at] = clip(q0 - d);
                if (p) s[at - 2 * n] = (byte) (p1 + Math.clamp(p2 + (p0 + q0 + 1 >> 1) - 2 * p1 >> 1, -most, most));
                if (q) s[at + n] = (byte) (q1 + Math.clamp(q2 + (p0 + q0 + 1 >> 1) - 2 * q1 >> 1, -most, most));
                continue;
            }
            boolean near = Math.abs(p0 - q0) < (alpha >> 2) + 2;
            if (p && near) {
                int p3 = s[at - 4 * n] & 255;
                s[at - n] = (byte) (p2 + 2 * p1 + 2 * p0 + 2 * q0 + q1 + 4 >> 3);
                s[at - 2 * n] = (byte) (p2 + p1 + p0 + q0 + 2 >> 2);
                s[at - 3 * n] = (byte) (2 * p3 + 3 * p2 + p1 + p0 + q0 + 4 >> 3);
            } else s[at - n] = (byte) (2 * p1 + p0 + q1 + 2 >> 2);
            if (q && near) {
                int q3 = s[at + 3 * n] & 255;
                s[at] = (byte) (p1 + 2 * p0 + 2 * q0 + 2 * q1 + q2 + 4 >> 3);
                s[at + n] = (byte) (p0 + q0 + q1 + q2 + 2 >> 2);
                s[at + 2 * n] = (byte) (2 * q3 + 3 * q2 + q1 + q0 + p0 + 4 >> 3);
            } else s[at] = (byte) (2 * q1 + q0 + p1 + 2 >> 2);
        }
    }

    private static void chroma(byte[] s, int at, int n, int along, int qp, int strength) {
        int alpha = ALPHA[qp], beta = BETA[qp];
        for (int i = 0; i < 2; i++, at += along) {
            int p0 = s[at - n] & 255, p1 = s[at - 2 * n] & 255, q0 = s[at] & 255, q1 = s[at + n] & 255;
            if (Math.abs(p0 - q0) >= alpha || Math.abs(p1 - p0) >= beta || Math.abs(q1 - q0) >= beta) continue;
            if (strength < 4) {
                int limit = MOST[strength - 1][qp] + 1, d = Math.clamp((q0 - p0) * 4 + p1 - q1 + 4 >> 3, -limit, limit);
                s[at - n] = clip(p0 + d);
                s[at] = clip(q0 - d);
            } else {
                s[at - n] = (byte) (2 * p1 + p0 + q1 + 2 >> 2);
                s[at] = (byte) (2 * q1 + q0 + p1 + 2 >> 2);
            }
        }
    }

    private static byte clip(int v) {
        return (byte) Math.clamp(v, 0, 255);
    }
}
