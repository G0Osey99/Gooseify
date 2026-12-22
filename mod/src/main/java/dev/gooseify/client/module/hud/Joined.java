package dev.gooseify.client.module.hud;

/** When the current connection began. Moving between a network's servers keeps the same connection. */
public final class Joined {
    private static volatile long at = System.currentTimeMillis();

    private Joined() {
    }

    public static void now() {
        at = System.currentTimeMillis();
    }

    static long at() {
        return at;
    }
}
