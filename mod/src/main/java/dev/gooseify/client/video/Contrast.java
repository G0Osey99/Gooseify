package dev.gooseify.client.video;

/** Makes the rounding finer where a picture has little contrast, such as at night, in fog and in the sky: errors show most there, and cost least to avoid. */
final class Contrast {
    private static final int FINER = 7, COARSER = 2;
    private static final double PER = 4, MID = 12;

    private Contrast() {
    }

    /** What to add to the step for a macroblock: so many for each doubling of how far its samples stray from their mean. */
    static int offset(Source s, int mx, int my) {
        int at = my * 16 * s.w + mx * 16, sum = 0, squares = 0;
        for (int r = 0; r < 16; r++, at += s.w)
            for (int x = 0; x < 16; x++) {
                int v = s.y[at + x] & 255;
                sum += v;
                squares += v * v;
            }
        double variance = Math.max(0, squares - (double) sum * sum / 256) / 256;
        return Math.clamp(Math.round(PER / 2 * Math.log((variance + 0.5) / (MID * MID)) / Math.log(2)), -FINER, COARSER);
    }
}
