package dev.gooseify.client.module.pvp;

/** Eases between magnifications. It follows the clock, so it feels the same at any frame rate. */
final class ZoomCurve {
    static final double MOST = 30, LEAST = 1.2;
    /** Each second closes the gap e^14 times over, which takes about a fifth of a second to look finished. */
    private static final double SPEED = 14;
    private static final double NOTCH = 1.18;

    private double now = 1;

    /** Magnification is multiplied, not added, so the easing works on its logarithm. */
    void advance(double target, double seconds, boolean smooth) {
        double gap = Math.log(now / target) * Math.exp(-seconds * SPEED);
        now = smooth && Math.abs(gap) > 0.001 ? target * Math.exp(gap) : target;
    }

    double now() {
        return now;
    }

    /** One notch of the mouse wheel. */
    static double scrolled(double level, int notches) {
        return Math.clamp(level * Math.pow(NOTCH, notches), LEAST, MOST);
    }
}
