package dev.gooseify.core.stats;

import dev.gooseify.core.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** Who is waiting to be looked up: your lobby first, then people from chat, one of those at a time. */
final class LookupQueue {
    static final int WORKERS = 6;
    private static final long CHAT_WAIT_MS = 20_000; // someone who spoke that long ago has scrolled by
    private static final long CHAT_PAUSE_MS = 120;

    record Job(String name, Hypixel.Priority priority, long at) {}

    private final Clock clock;
    private final Map<String, Job> waiting = new LinkedHashMap<>();
    private final Set<String> inFlight = new HashSet<>();
    private int active, lobbyActive;
    private boolean chatActive;
    private long chatReadyAt, heldUntil;

    LookupQueue(Clock clock) {
        this.clock = clock;
    }

    /** Unless a lookup is already waiting or being made. */
    synchronized void add(String name, Hypixel.Priority priority) {
        String key = StatsCache.key(name);
        if (!inFlight.contains(key)) waiting.putIfAbsent(key, new Job(name, priority, clock.millis()));
    }

    /** A player who only spoke in chat turned up in your lobby. */
    synchronized void promote(String name) {
        waiting.computeIfPresent(StatsCache.key(name), (k, j) -> new Job(j.name(), Hypixel.Priority.LOBBY, j.at()));
    }

    synchronized boolean pending(String name) {
        String key = StatsCache.key(name);
        return waiting.containsKey(key) || inFlight.contains(key);
    }

    /** Chat jobs that waited too long, removed. */
    synchronized List<String> expire() {
        List<String> late = new ArrayList<>();
        waiting.values().removeIf(j -> {
            boolean old = j.priority() == Hypixel.Priority.CHAT && clock.millis() - j.at() > CHAT_WAIT_MS;
            if (old) late.add(j.name());
            return old;
        });
        return late;
    }

    synchronized Optional<Job> take(BooleanSupplier chatAllowed) {
        if (active >= WORKERS || clock.millis() < heldUntil) return Optional.empty();
        Job next = waiting.values().stream().filter(j -> j.priority() == Hypixel.Priority.LOBBY).findFirst()
                .orElseGet(() -> chat(chatAllowed));
        if (next == null) return Optional.empty();
        String key = StatsCache.key(next.name());
        waiting.remove(key);
        inFlight.add(key);
        ++active;
        if (next.priority() == Hypixel.Priority.LOBBY) ++lobbyActive;
        else chatActive = true;
        return Optional.of(next);
    }

    private Job chat(BooleanSupplier allowed) {
        if (chatActive || clock.millis() < chatReadyAt || !allowed.getAsBoolean()) return null;
        return waiting.values().stream().findFirst().orElse(null);
    }

    synchronized void done(Job job) {
        inFlight.remove(StatsCache.key(job.name()));
        --active;
        if (job.priority() == Hypixel.Priority.LOBBY) {
            --lobbyActive;
        } else {
            chatActive = false;
            chatReadyAt = clock.millis() + CHAT_PAUSE_MS;
        }
    }

    /** Takes nothing for a moment. */
    synchronized void hold(long ms) {
        heldUntil = clock.millis() + ms;
    }

    synchronized boolean lobbyBusy() {
        return lobbyActive > 0 || waiting.values().stream().anyMatch(j -> j.priority() == Hypixel.Priority.LOBBY);
    }

    synchronized boolean idle() {
        return active == 0 && waiting.isEmpty();
    }

    /** Lobby lookups not yet started, removed. */
    synchronized List<String> leaveLobby() {
        List<String> dropped = new ArrayList<>();
        waiting.values().removeIf(j -> {
            boolean lobby = j.priority() == Hypixel.Priority.LOBBY;
            if (lobby) dropped.add(j.name());
            return lobby;
        });
        return dropped;
    }
}
