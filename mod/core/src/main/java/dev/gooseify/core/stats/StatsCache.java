package dev.gooseify.core.stats;

import com.google.gson.JsonElement;
import dev.gooseify.core.Clock;
import dev.gooseify.core.util.Json;
import dev.gooseify.core.util.Store;
import dev.gooseify.core.util.Text;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

/** Everyone looked up, by name. Reads never block. Kept on disk, so a restart doesn't ask about everyone again. */
final class StatsCache {
    // How long a lookup is good for. Hypixel's API policy asks for hours. Nicks change hands, so sooner.
    private static final long STATS_GOOD_SEC = 2 * 3600, NICK_GOOD_SEC = 30 * 60, SAVE_EVERY_MS = 30_000;
    private static final String FILE = "stats_cache.json";

    private final Clock clock;
    private final Store store;
    private final ConcurrentHashMap<String, PlayerStats> players = new ConcurrentHashMap<>();
    private volatile boolean dirty;
    private long savedAt;

    StatsCache(Clock clock, Store store) {
        this.clock = clock;
        this.store = store;
        this.savedAt = clock.millis();
    }

    static String key(String name) { return Text.lower(name); }

    PlayerStats get(String name) { return players.get(key(name)); }
    List<PlayerStats> all() { return List.copyOf(players.values()); }

    void put(PlayerStats s) {
        players.put(key(s.name()), s);
        dirty = true;
    }

    void remove(String name) { players.remove(key(name)); }

    /** Drops a player who was never answered. */
    void forgetPending(String name) {
        players.computeIfPresent(key(name), (k, s) -> s.state() == PlayerStats.State.PENDING ? null : s);
    }

    void update(String name, UnaryOperator<PlayerStats> change) {
        players.computeIfPresent(key(name), (k, s) -> {
            PlayerStats next = change.apply(s);
            if (!next.equals(s)) dirty = true;
            return next;
        });
    }

    /** As {@link #update}, unless the cache has moved on to someone else with this name. */
    void update(String name, String uuid, UnaryOperator<PlayerStats> change) {
        update(name, s -> s.uuid().equals(uuid) ? change.apply(s) : s);
    }

    boolean fresh(PlayerStats s) {
        long good = s.state() == PlayerStats.State.NICKED ? NICK_GOOD_SEC : STATS_GOOD_SEC;
        return clock.epochSeconds() - s.fetchedAt() <= good;
    }

    void load() {
        var read = store.read(FILE);
        if (read.result() != Store.Result.OK) return;
        Json.items(Json.get(Json.parse(read.text()), "players")).stream()
                .map(StatsJson::player)
                .filter(Objects::nonNull)
                .filter(s -> !s.name().isEmpty() && fresh(s))
                .forEach(s -> players.putIfAbsent(key(s.name()), s));
    }

    boolean saveDue() { return dirty && clock.millis() - savedAt >= SAVE_EVERY_MS; }

    synchronized void save() {
        if (!dirty) return;
        dirty = false;
        savedAt = clock.millis();
        List<JsonElement> good = players.values().stream()
                .filter(s -> s.resolved() && fresh(s))
                .<JsonElement>map(StatsJson::player)
                .toList();
        store.write(FILE, Json.write(Json.object("version", 1, "players", Json.array(good))));
    }

    void clear() {
        players.clear();
        dirty = false;
        store.delete(FILE);
    }
}
