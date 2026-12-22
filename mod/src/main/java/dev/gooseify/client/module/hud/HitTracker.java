package dev.gooseify.client.module.hud;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Works out which of the player's attacks landed. An attack is only a click; it counts as a hit when the server says
 * its target was hurt soon after. Times are in milliseconds.
 */
final class HitTracker {
    /** Longest wait between an attack and hearing that it hurt. */
    static final long ANSWER = 1000;
    /** A target can't be hurt again for half a second, so clicks in that time belong to the same hit. */
    static final long IMMUNE = 450;
    static final long COMBO_LASTS = 3000, REACH_LASTS = 2500;
    private static final int NOBODY = Integer.MIN_VALUE;

    private record Attack(long time, double distance) {
    }

    private final Deque<Attack> waiting = new ArrayDeque<>();
    private int target = NOBODY, comboTarget = NOBODY;
    private int combo;
    private long lastHit;
    private double lastDistance = Double.NaN;

    void attacked(int id, double distance, long now) {
        if (id != target) waiting.clear();
        target = id;
        waiting.add(new Attack(now, distance));
        expire(now);
    }

    /** The server says someone was hurt. True if that was the player's doing. */
    boolean hurt(int id, long now) {
        if (id != target) return false;
        expire(now);
        Attack landed = waiting.poll();
        if (landed == null) return false;
        while (!waiting.isEmpty() && waiting.peek().time - landed.time < IMMUNE) waiting.poll();
        if (id != comboTarget || now - lastHit > COMBO_LASTS) combo = 0;
        comboTarget = id;
        combo++;
        lastHit = now;
        lastDistance = landed.distance;
        return true;
    }

    /** The player was hurt, so the combo is over. */
    void selfHurt() {
        combo = 0;
    }

    void clear() {
        waiting.clear();
        target = comboTarget = NOBODY;
        combo = 0;
        lastDistance = Double.NaN;
    }

    int combo(long now) {
        return now - lastHit > COMBO_LASTS ? 0 : combo;
    }

    /** Blocks to the last hit, or NaN once it's old. */
    double distance(long now) {
        return now - lastHit > REACH_LASTS ? Double.NaN : lastDistance;
    }

    private void expire(long now) {
        while (!waiting.isEmpty() && now - waiting.peek().time > ANSWER) waiting.poll();
    }
}
