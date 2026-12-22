package dev.gooseify.core.stats;

import dev.gooseify.core.Clock;

/** What is known about the Hypixel key in use, and whether lookups work. */
final class KeyGuard {
    enum State { OK, MISSING, REFUSED }

    private static final long REFUSED_MS = 10 * 60_000;
    private final Clock clock;
    private String key = "";
    private long refusedUntil, answeredAt = -1;
    private String trouble = "";

    KeyGuard(Clock clock) {
        this.clock = clock;
    }

    /** True for a new key, of which nothing is known yet. */
    synchronized boolean update(String next) {
        if (next.equals(key)) return false;
        key = next;
        refusedUntil = 0;
        answeredAt = -1;
        trouble = "";
        return true;
    }

    synchronized String key() { return key; }

    synchronized boolean usable() { return !key.isEmpty() && clock.millis() >= refusedUntil; }

    synchronized boolean refused(String used) { return used.equals(key) && clock.millis() < refusedUntil; }

    synchronized void refuse(String used) {
        if (used.equals(key)) refusedUntil = clock.millis() + REFUSED_MS;
    }

    synchronized void answered(String used) {
        if (!used.equals(key)) return;
        answeredAt = clock.millis();
        trouble = "";
    }

    synchronized void trouble(String what) { trouble = what; }

    synchronized State state() {
        if (key.isEmpty()) return State.MISSING;
        return usable() ? State.OK : State.REFUSED;
    }

    synchronized Health health() {
        if (key.isEmpty()) return Health.OFF;
        int ago = answeredAt < 0 ? -1 : (int) ((clock.millis() - answeredAt) / 1000);
        Health.Level level = !usable() ? Health.Level.REFUSED : !trouble.isEmpty() ? Health.Level.TROUBLE
                : answeredAt >= 0 ? Health.Level.WORKING : Health.Level.CHECKING;
        return new Health(level, ago, trouble);
    }
}
