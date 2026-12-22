package dev.gooseify.client.module.pvp;

/** How much of the last picture to keep. */
final class BlurMath {
    /** Seconds for a trail to fade to about a third at full strength. */
    private static final double LONGEST = 0.08;

    private BlurMath() {
    }

    /**
     * The share of the old picture left after this long. Two short frames keep as much between them as one long one,
     * so a trail lasts equally long at any frame rate.
     */
    static float keep(double seconds, double strength) {
        if (strength <= 0) return 0;
        return (float) Math.exp(-Math.max(0, seconds) / (LONGEST * strength));
    }
}
