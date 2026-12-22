package dev.gooseify.client.module.pvp;

/** Keeps a key held after a tap, until the next one. A longer press can still work like an ordinary held key. */
final class Latch {
    /** Milliseconds. Anything shorter is a tap. */
    static final long TAP = 250;

    private boolean held;
    private boolean down;
    private long since;

    boolean held() {
        return held;
    }

    void press(long now) {
        held = !held;
        down = true;
        since = now;
    }

    /** Call often with whether the key is really down. With holdWorks, letting go of a long press lets go. */
    void watch(boolean reallyDown, long now, boolean holdWorks) {
        if (!down || reallyDown) return;
        down = false;
        if (holdWorks && now - since > TAP) held = false;
    }

    void set(boolean next) {
        held = next;
        down = false;
    }
}
