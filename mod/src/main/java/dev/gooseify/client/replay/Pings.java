package dev.gooseify.client.replay;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.DoubleUnaryOperator;

/**
 * How much later or earlier than thought another player saw everyone else. That's their ping, and Hypixel doesn't tell
 * it. But whoever hits someone who runs past has their crosshair on them as they saw them, so each hit says a little of
 * how long ago that was.
 */
final class Pings {
    /** In milliseconds from what's thought: the ends of what's tried, and the steps. */
    static final int LEAST = -50, MOST = 250, STEP = 25;
    private static final int TRIED = (MOST - LEAST) / STEP + 1;
    /** In degrees. Nobody has their crosshair just in the middle, and a hit further away than a few of these was someone else's. */
    private static final double LOOSE = 5, FAR = 3;
    /** How far off it is in most cases, in milliseconds: if the server didn't say, and if it did. */
    private static final double GUESSED = 60, KNOWN = 20;
    /** What came long ago counts less: a ping changes, and a replay is watched again and again. */
    private static final double FADES = 0.97;

    private final Map<UUID, double[]> misses = new HashMap<>();

    /** @param off by how many degrees they'd have looked past whoever they hit, had they seen them so much later than thought */
    void hit(UUID who, DoubleUnaryOperator off) {
        double[] seen = new double[TRIED];
        double least = Double.MAX_VALUE;
        for (int i = 0; i < TRIED; i++) {
            double by = off.applyAsDouble(LEAST + i * STEP) / LOOSE;
            seen[i] = Math.min(by * by, FAR * FAR);
            least = Math.min(least, seen[i]);
        }
        if (!(least < FAR * FAR)) return;
        double[] all = misses.computeIfAbsent(who, each -> new double[TRIED]);
        for (int i = 0; i < TRIED; i++) all[i] = all[i] * FADES + seen[i];
    }

    /** In milliseconds from what's thought. Nothing until they've hit someone who moved. */
    double of(UUID who, boolean known) {
        double[] all = misses.get(who);
        if (all == null) return 0;
        double spread = known ? KNOWN : GUESSED, sum = 0, weight = 0, least = Double.MAX_VALUE;
        double[] costs = new double[TRIED];
        for (int i = 0; i < TRIED; i++) {
            double by = (LEAST + i * STEP) / spread;
            costs[i] = all[i] + by * by;
            least = Math.min(least, costs[i]);
        }
        for (int i = 0; i < TRIED; i++) {
            double likely = Math.exp((least - costs[i]) / 2);
            weight += likely;
            sum += likely * (LEAST + i * STEP);
        }
        return sum / weight;
    }
}
