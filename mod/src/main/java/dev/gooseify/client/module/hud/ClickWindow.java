package dev.gooseify.client.module.hud;

/** Counts presses in the last second. */
final class ClickWindow {
    private static final long WINDOW = 1000;

    private final long[] times = new long[256];
    private int oldest, count;

    void press(long now) {
        if (count == times.length) drop();
        times[(oldest + count++) % times.length] = now;
    }

    int count(long now) {
        while (count > 0 && now - times[oldest] >= WINDOW) drop();
        return count;
    }

    private void drop() {
        oldest = (oldest + 1) % times.length;
        count--;
    }
}
