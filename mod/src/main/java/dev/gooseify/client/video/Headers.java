package dev.gooseify.client.video;

/** The parameter sets and slice headers of the H.264 stream (clause 7.3), and their wrapping. */
final class Headers {
    private static final int MAIN = 77, FRAME_BITS = 8;
    /** Table A-1: each level's macroblocks a second, macroblocks a frame, and kbit/s. Lower levels only shorten vectors, so none is used. */
    private static final int[][] LEVELS = {{31, 108_000, 3_600, 14_000}, {32, 216_000, 5_120, 20_000}, {40, 245_760, 8_192, 20_000}, {41, 245_760, 8_192, 50_000},
            {42, 522_240, 8_704, 50_000}, {50, 589_824, 22_080, 135_000}, {51, 983_040, 36_864, 240_000}, {52, 2_073_600, 36_864, 240_000},
            {60, 4_177_920, 139_264, 240_000}, {61, 8_355_840, 139_264, 480_000}, {62, 16_711_680, 139_264, 800_000}};

    private Headers() {
    }

    static int level(int mw, int mh, int fps, int kbits) {
        for (int[] l : LEVELS) if (mw * mh <= l[2] && (long) mw * mh * fps <= l[1] && kbits <= l[3] && Math.max(mw, mh) <= Math.sqrt(8.0 * l[2])) return l[0];
        return 62;
    }

    /** The sequence parameter set, as a whole NAL unit. */
    static byte[] sequence(int width, int height, int fps, int level, int refs) {
        int mw = width + 15 >> 4, mh = height + 15 >> 4, cutX = mw * 16 - width, cutY = mh * 16 - height;
        Bits b = new Bits(64);
        b.put(8, MAIN);
        // Keeps to all the rules of the main profile.
        b.put(8, 0x40);
        b.put(8, level);
        b.ue(0);
        b.ue(FRAME_BITS - 4);
        // Pictures are shown in the order they're coded.
        b.ue(2);
        b.ue(refs);
        b.put(1, 0);
        b.ue(mw - 1);
        b.ue(mh - 1);
        b.put(1, 1);
        b.put(1, 1);
        b.put(1, cutX + cutY > 0 ? 1 : 0);
        if (cutX + cutY > 0) {
            b.ue(0);
            b.ue(cutX / 2);
            b.ue(0);
            b.ue(cutY / 2);
        }
        b.put(1, 1);
        // Square samples.
        b.put(1, 1);
        b.put(8, 1);
        b.put(1, 0);
        // Limited range, and BT.709 for primaries, transfer and matrix.
        b.put(1, 1);
        b.put(3, 5);
        b.put(1, 0);
        b.put(1, 1);
        b.put(24, 0x010101);
        // Chroma lies on the left one of each two samples, as it does by default.
        b.put(1, 1);
        b.ue(0);
        b.ue(0);
        // Two ticks to a frame, always.
        b.put(1, 1);
        b.put(32, 1);
        b.put(32, 2L * fps);
        b.put(1, 1);
        b.put(1, 0);
        b.put(1, 0);
        b.put(1, 0);
        // Nothing is reordered, so players needn't hold frames back.
        b.put(1, 1);
        b.put(1, 1);
        b.ue(0);
        b.ue(0);
        b.ue(12);
        b.ue(11);
        b.ue(0);
        b.ue(refs);
        b.put(1, 1);
        b.align(0);
        return wrap(0x67, b.bytes, b.size);
    }

    /** The picture parameter set. */
    static byte[] picture(int refs) {
        Bits b = new Bits(16);
        b.ue(0);
        b.ue(0);
        b.put(1, 1);
        b.put(1, 0);
        b.ue(0);
        b.ue(refs - 1);
        b.ue(0);
        b.put(3, 0);
        b.se(0);
        b.se(0);
        b.se(0);
        b.put(1, 1);
        b.put(2, 0);
        b.put(1, 1);
        b.align(0);
        return wrap(0x68, b.bytes, b.size);
    }

    /** A slice header, filled up with ones to where the arithmetic coder starts. {@code since} counts frames since the last key frame. */
    static void slice(Bits b, boolean key, int since, int keys, int qp, int refs, int most) {
        b.reset();
        b.ue(0);
        b.ue(key ? 7 : 5);
        b.ue(0);
        b.put(FRAME_BITS, since);
        if (key) b.ue(keys & 1);
        if (!key) {
            b.put(1, refs != most ? 1 : 0);
            if (refs != most) b.ue(refs - 1);
            b.put(1, 0);
        }
        if (key) b.put(2, 0);
        else b.put(1, 0);
        if (!key) b.ue(0);
        b.se(qp - 26);
        b.ue(0);
        b.se(0);
        b.se(0);
        b.align(1);
    }

    /** Puts a NAL unit's header before its bytes, and a 3 wherever they could be taken for a start code. */
    static byte[] wrap(int head, byte[] from, int size) {
        int more = 0, zeros = 0;
        for (int i = 0; i < size; i++) {
            if (zeros == 2 && (from[i] & ~3) == 0) {
                more++;
                zeros = 0;
            }
            zeros = from[i] == 0 ? zeros + 1 : 0;
        }
        byte[] out = new byte[size + more + 1];
        out[0] = (byte) head;
        if (more == 0) {
            System.arraycopy(from, 0, out, 1, size);
            return out;
        }
        zeros = 0;
        for (int i = 0, o = 1; i < size; i++) {
            if (zeros == 2 && (from[i] & ~3) == 0) {
                out[o++] = 3;
                zeros = 0;
            }
            out[o++] = from[i];
            zeros = from[i] == 0 ? zeros + 1 : 0;
        }
        return out;
    }
}
