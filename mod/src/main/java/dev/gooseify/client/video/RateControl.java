package dev.gooseify.client.video;

/**
 * Chooses how coarsely each frame is rounded. It aims for the same good quality throughout, so quiet scenes come out small, and only gets coarser
 * where fast ones would go over a limit for long.
 */
final class RateControl {
    /** The step for frames like the last, and how much finer key frames are, as all after them build on those. */
    private static final int GOOD = 27, KEY = 4, COARSEST = 44;
    /** The limit at 1080p and 60 frames a second. */
    private static final double LIMIT = 24_000_000;
    /** For how many seconds a burst may go on at twice the limit. */
    private static final double BURST = 0.75;

    private final double each, room;
    /** Bits over the limit so far, guessing for frames that aren't written yet, and those guesses. */
    private double over;
    private final double[] guesses = new double[32];
    /** How many bits a frame would take at step 0, by the latest ones. */
    private double hard, hardKey;
    private int last = GOOD;

    RateControl(int width, int height, int fps) {
        double limit = LIMIT * Math.pow((double) width * height * fps / (1920.0 * 1080 * 60), 0.75);
        each = Math.max(limit, 500_000) / fps;
        room = each * fps * BURST;
        over = -room;
    }

    /** The most a second may take in kbit, for the level. */
    static int kbits(int width, int height, int fps) {
        return (int) (1.5 * new RateControl(width, height, fps).each * fps / 1000);
    }

    int step(int number, boolean key) {
        double may = each * Math.clamp(1 - over / room, 0.25, 2);
        int need = hard == 0 ? GOOD : (int) Math.ceil(6 * Math.log(hard / may) / Math.log(2));
        last = Math.clamp(need, Math.max(GOOD, last - 1), Math.max(GOOD, Math.min(COARSEST, last + 3)));
        int qp = key ? last - KEY : last;
        double guess = (key ? hardKey : hard) * Math.pow(2, -qp / 6.0);
        guesses[number & 31] = guess;
        over = Math.max(-room, over + guess - each);
        return qp;
    }

    void wrote(int number, boolean key, int qp, long bits) {
        over += bits - guesses[number & 31];
        double all = bits * Math.pow(2, qp / 6.0);
        if (key) hardKey = all;
        else hard = hard == 0 ? all : hard + (all - hard) * 0.4;
    }
}
