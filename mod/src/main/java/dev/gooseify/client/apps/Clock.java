package dev.gooseify.client.apps;

/**
 * Windows says when a sound was played by its own counter, in steps of 100 ns. Java's nanoTime() comes from the same counter, but nobody promises
 * where it starts, so that's measured.
 */
final class Clock {
    private static final long SECOND = 1_000_000_000;
    private static final int TRIES = 5;

    private final long frequency = Windows.frequency();
    private volatile long ahead;

    Clock() {
        measure();
    }

    /** Reads both, one between two of the other, and believes the try where they were closest together. */
    void measure() {
        long closest = Long.MAX_VALUE, best = 0;
        for (int i = 0; i < TRIES; i++) {
            long before = System.nanoTime(), counter = Windows.counter(), after = System.nanoTime();
            if (after - before >= closest) continue;
            closest = after - before;
            best = before + closest / 2 - nanos(counter, frequency);
        }
        ahead = best;
    }

    /** The System.nanoTime() of a moment that Windows gave. */
    long at(long steps) {
        return steps * 100 + ahead;
    }

    /** A plain multiplication would run over after a few minutes. */
    static long nanos(long counter, long frequency) {
        return counter / frequency * SECOND + counter % frequency * SECOND / frequency;
    }
}
