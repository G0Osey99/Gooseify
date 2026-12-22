package dev.gooseify.core.stats;

import dev.gooseify.core.Clock;
import dev.gooseify.core.net.Http;

/**
 * Hypixel's rate limit, from the headers on every reply: when none are left, wait for the reset instead of being
 * refused; after a 429, wait as long as Hypixel says.
 */
final class RateLimit {
    private final Clock clock;
    private int remaining = -1; // -1: not known yet
    private int limit = 300;
    private int inFlight;
    private long resetAt;

    RateLimit(Clock clock) {
        this.clock = clock;
    }

    synchronized void reset() {
        remaining = -1;
        resetAt = 0;
    }

    synchronized boolean exhausted() {
        return remaining == 0 && clock.millis() < resetAt;
    }

    /** Whether people who only spoke in chat may be looked up: the last requests are kept for your next lobby. */
    synchronized boolean chatMayAsk() {
        return remaining < 0 || clock.millis() >= resetAt || remaining > Math.min(100, limit / 2);
    }

    /** Takes one request. False: none left, so it shouldn't be made. */
    synchronized boolean acquire() {
        if (exhausted()) return false;
        if (clock.millis() < resetAt && remaining > 0) --remaining;
        ++inFlight;
        return true;
    }

    /** current: it answers for the key in use. An old key's reply says nothing about the new one. */
    synchronized void note(Http.Response r, boolean current) {
        if (inFlight > 0) --inFlight;
        if (!current) return;
        long now = clock.millis();
        int left = r.headerInt("RateLimit-Remaining"), reset = r.headerInt("RateLimit-Reset");
        if (r.headerInt("RateLimit-Limit") > 0) limit = r.headerInt("RateLimit-Limit");
        if (r.status() == 429) {
            int retry = r.headerInt("Retry-After");
            remaining = 0;
            resetAt = now + 1000L * Math.min(reset > 0 ? reset : retry > 0 ? retry : 10, 600);
            return;
        }
        long next = reset >= 0 ? now + 1000L * Math.min(reset, 600) : resetAt;
        if (left >= 0) {
            // The reply may not count what's still on its way, and replies can come out of order: within a window the
            // number only goes down.
            boolean newWindow = remaining < 0 || now >= resetAt || next > resetAt + 5000;
            int room = Math.max(0, left - inFlight);
            remaining = newWindow ? room : Math.min(remaining, room);
        }
        resetAt = next;
    }
}
