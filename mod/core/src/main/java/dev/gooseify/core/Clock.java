package dev.gooseify.core;

/** Time, so tests can move it. */
public interface Clock {
    /** Milliseconds that only go forward, for delays and ages. */
    long millis();

    /** Unix time in milliseconds, for what is saved. */
    long epochMillis();

    default long epochSeconds() {
        return epochMillis() / 1000;
    }

    static Clock system() {
        return new Clock() {
            @Override public long millis() { return System.nanoTime() / 1_000_000; }
            @Override public long epochMillis() { return System.currentTimeMillis(); }
        };
    }
}
