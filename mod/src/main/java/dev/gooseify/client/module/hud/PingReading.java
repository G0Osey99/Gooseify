package dev.gooseify.client.module.hud;

/**
 * Chooses the ping to show from what the client has already been told. The player list is best, but Hypixel puts 1 or 0
 * there in its games, and every server says 0 until it has measured. Then the last real figure from this connection
 * stands, and before there is one, what the server list measured.
 */
final class PingReading {
    private int figure = -1;
    private boolean live;

    /** A new connection: nothing is known about it yet. */
    void clear() {
        figure = -1;
        live = false;
    }

    /**
     * @param listed   the player's own entry in the player list, or -1 without one
     * @param measured what the server list measured before joining, or 0 or less if it didn't
     */
    void update(int listed, long measured, boolean onHypixel) {
        live = listed > (onHypixel ? 1 : 0);
        if (live) figure = listed;
        else if (figure < 0 && measured > 0) figure = (int) Math.min(measured, 9999);
    }

    /** Milliseconds, or -1 if nothing true is known. */
    int figure() {
        return figure;
    }

    /** Whether that's what the server says now, not something remembered. */
    boolean live() {
        return live;
    }
}
