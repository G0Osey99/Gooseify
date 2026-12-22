package dev.gooseify.client.util;

/**
 * Keeps a box from twitching while the number in it changes: it grows at once, but only shrinks after the content has
 * been narrower for a while.
 */
public final class Steady {
    private static final long SETTLE = 3000;

    private float held, widest;
    private long since;

    public float hold(float width) {
        return hold(width, System.currentTimeMillis());
    }

    /** The same, at a time given in milliseconds. */
    public float hold(float width, long now) {
        if (width >= held) {
            held = width;
            widest = 0;
            since = now;
            return held;
        }
        widest = Math.max(widest, width);
        if (now - since > SETTLE) {
            held = widest;
            widest = 0;
            since = now;
        }
        return held;
    }
}
