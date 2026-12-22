package dev.gooseify.core.data;

import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.util.Json;
import dev.gooseify.core.util.Text;
import com.google.gson.JsonElement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Players by account, or by name where the account isn't known. Not thread-safe. */
final class EncounterBook {
    // Someone met once goes after half a year, and there are never more than this many.
    private static final long FORGET_SEC = 180L * 24 * 3600, SAME_GAME_SEC = 3 * 3600; // server names are reused
    private static final int MOST = 10_000;

    private final Map<String, Encounter> byKey = new HashMap<>();
    private final Map<String, String> keyOf = new HashMap<>(); // lower-case name -> byKey's key

    EncounterBook() {}

    EncounterBook copy() {
        var copy = new EncounterBook();
        copy.byKey.putAll(byKey);
        copy.keyOf.putAll(keyOf);
        return copy;
    }

    int size() { return byKey.size(); }
    List<Encounter> all() { return List.copyOf(byKey.values()); }
    void clear() { byKey.clear(); keyOf.clear(); }

    Optional<Encounter> find(String name, String uuid) {
        if (!uuid.isEmpty()) {
            Encounter e = byKey.get(uuid);
            return Optional.ofNullable(e != null ? e : byKey.get("n:" + Text.lower(name))); // from before their account was known
        }
        String key = keyOf.get(Text.lower(name));
        return Optional.ofNullable(key == null ? null : byKey.get(key));
    }

    private String keyFor(String name, String uuid) {
        if (!uuid.isEmpty()) return uuid;
        return keyOf.getOrDefault(Text.lower(name), "n:" + Text.lower(name));
    }

    // Finds or adds a player, takes on this name and account, and returns the key.
    private String claim(String name, String uuid) {
        String lower = Text.lower(name), key = keyFor(name, uuid);
        Encounter old = uuid.isEmpty() ? null : byKey.remove("n:" + lower);
        if (old != null) byKey.merge(uuid, old, EncounterBook::combine);
        Encounter had = byKey.get(key);
        if (had != null && !Text.lower(had.name()).equals(lower)) keyOf.remove(Text.lower(had.name()), key);
        Encounter now = had == null ? new Encounter(name, uuid, 0, 0, 0, "", GameMode.BEDWARS)
                : new Encounter(name, uuid.isEmpty() ? had.uuid() : uuid, had.games(), had.first(), had.last(), had.server(), had.mode());
        byKey.put(key, now);
        keyOf.put(lower, key);
        return key;
    }

    private static long earliest(long a, long b) {
        return a == 0 ? b : b == 0 ? a : Math.min(a, b);
    }

    // Two records of the same player, added up.
    private static Encounter combine(Encounter a, Encounter b) {
        Encounter last = b.last() >= a.last() ? b : a;
        return new Encounter(a.name(), a.uuid().isEmpty() ? b.uuid() : a.uuid(), a.games() + b.games(),
                earliest(a.first(), b.first()), last.last(), last.server(), last.mode());
    }

    static boolean sameGame(Encounter e, String server, long now) {
        return !server.isEmpty() && e.server().equals(server) && now - e.last() < SAME_GAME_SEC;
    }

    /** Counts this game once. True if something worth saving changed. */
    boolean seen(String name, String uuid, String server, GameMode mode, long now) {
        String key = claim(name, uuid);
        Encounter e = byKey.get(key);
        boolean counted = sameGame(e, server, now);
        byKey.put(key, new Encounter(e.name(), e.uuid(), e.games() + (counted ? 0 : 1), e.first() == 0 ? now : e.first(), now,
                counted ? e.server() : server, mode));
        // A /who can come before the sidebar says which mode this is.
        return !counted || e.mode() != mode;
    }

    /** From a backup: no game counts twice. True if it added anything. */
    boolean restore(Encounter e) {
        Optional<Encounter> had = find(e.name(), e.uuid());
        boolean newer = had.isEmpty() || e.last() > had.get().last();
        boolean longer = had.isPresent() && e.first() != 0 && e.first() < had.get().first();
        if (had.isPresent() && e.games() <= had.get().games() && !newer && !longer) return false;
        // An older name must not take over the one they have now.
        String name = newer ? e.name() : had.get().name();
        String uuid = e.uuid().isEmpty() && had.isPresent() ? had.get().uuid() : e.uuid();
        String key = claim(name, uuid);
        Encounter now = byKey.get(key), last = e.last() > now.last() ? e : now;
        byKey.put(key, new Encounter(now.name(), now.uuid(), Math.max(now.games(), e.games()), earliest(now.first(), e.first()),
                last.last(), last.server(), last.mode()));
        return true;
    }

    void prune(long now) {
        byKey.values().removeIf(e -> e.games() <= 1 && now - e.last() > FORGET_SEC);
        if (byKey.size() > MOST) {
            var oldest = byKey.values().stream().map(Encounter::last).sorted(Comparator.reverseOrder()).skip(MOST - 1L).findFirst().orElse(0L);
            byKey.values().removeIf(e -> e.last() < oldest);
        }
        keyOf.values().removeIf(key -> !byKey.containsKey(key));
    }

    static Optional<EncounterBook> parse(String text, java.util.function.UnaryOperator<String> serverId) {
        JsonElement array = Json.parse(text);
        if (!array.isJsonArray()) return Optional.empty();
        var book = new EncounterBook();
        for (JsonElement j : Json.items(array)) {
            if (Json.str(j, "name").isEmpty()) continue;
            // Entries without a mode are all Bed Wars.
            book.add(new Encounter(Json.str(j, "name"), Json.str(j, "uuid"), Json.integer(j, "games", 0), Json.whole(j, "first"),
                    Json.whole(j, "last"), serverId.apply(Json.str(j, "server")), GameMode.fromId(Json.str(j, "mode"))));
        }
        return Optional.of(book);
    }

    private void add(Encounter e) {
        String key = claim(e.name(), e.uuid());
        Encounter claimed = byKey.get(key);
        byKey.put(key, combine(claimed, e));
    }

    String write() {
        List<Object> out = new ArrayList<>();
        for (Encounter e : byKey.values()) {
            out.add(Json.object("name", e.name(), "uuid", e.uuid(), "games", e.games(), "first", e.first(), "last", e.last(),
                    "server", e.server(), "mode", e.mode().id()));
        }
        return Json.write(Json.array(out));
    }
}
