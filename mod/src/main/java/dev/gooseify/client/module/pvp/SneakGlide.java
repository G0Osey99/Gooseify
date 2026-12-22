package dev.gooseify.client.module.pvp;

/** How far the eyes are below standing height. 1.7 went down in one tick and came back up over a few. */
final class SneakGlide {
    /** Blocks. */
    static final float DROP = 0.08f;
    private static final float LEFT_EACH_TICK = 0.4f;

    private float last, now;

    void tick(boolean sneaking) {
        last = now;
        now = sneaking ? DROP : now * LEFT_EACH_TICK;
        if (now < 0.001f) now = 0;
    }

    float at(float tickDelta) {
        return last + (now - last) * tickDelta;
    }
}
