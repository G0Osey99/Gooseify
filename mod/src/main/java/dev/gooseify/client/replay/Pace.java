package dev.gooseify.client.replay;

/**
 * Gives each of the player's moves a tick of its own. The game ticks at the first frame after it's due, so by the clock
 * the moves are now 45 milliseconds apart and now 55, or three come at once after a slow frame. Played at those times,
 * one tick would have none of them and the next one two: the view stops, and jumps.
 */
final class Pace {
    static final int TICK = Playback.TICK;
    /** How far to look ahead for moves that come together, and how many: the game never catches up on more in one frame. */
    static final int AHEAD = 500, MOST = 10;
    /** In ticks. A move that's later than this comes after a pause, when there was nothing to write down. */
    private static final double PAUSE = 0.75;
    /** In milliseconds. */
    private static final double MOST_SHIFT = TICK * 1.5;

    private int last;
    private double shift;
    private boolean started;

    record State(int last, double shift, boolean started) {
    }

    /**
     * The tick for the first of these moves, at these times in milliseconds. The later ones tell how late the first is:
     * after a slow frame, some of them have to fit in before it.
     */
    int next(int[] times, int count) {
        double due = Double.MAX_VALUE;
        for (int i = 0; i < count; i++) due = Math.min(due, (double) times[i] / TICK - i);
        if (!started) {
            started = true;
            last = Math.max(0, (int) Math.round(due) - 1);
            shift = (last + 1 - due) * TICK;
            return ++last;
        }
        double late = due + shift / TICK - (last + 1);
        if (late > PAUSE) {
            // The best moment to be back within half a tick of the clock.
            if (Math.abs(shift) > TICK / 2.0) {
                late -= Math.signum(shift);
                shift -= Math.signum(shift) * TICK;
            }
            int skipped = Math.max(0, (int) Math.round(late));
            last += skipped;
            late -= skipped;
        } else if (late < -1.5) return last;
        shift -= late * TICK * 0.05;
        // Without a pause to be back in, a tick too few or too many is better than ever further from the clock.
        if (shift > MOST_SHIFT) {
            shift -= TICK;
            return last;
        }
        if (shift < -MOST_SHIFT) {
            shift += TICK;
            last++;
        }
        last++;
        return last;
    }

    /** How long after it happened something is seen, in milliseconds. The rest of the world has to be as late. */
    double shift() {
        return shift;
    }

    State state() {
        return new State(last, shift, started);
    }

    void to(State state) {
        last = state.last;
        shift = state.shift;
        started = state.started;
    }
}
