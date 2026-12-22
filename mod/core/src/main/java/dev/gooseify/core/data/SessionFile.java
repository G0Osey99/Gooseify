package dev.gooseify.core.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.gooseify.core.Clock;
import dev.gooseify.core.util.Json;
import dev.gooseify.core.util.Store;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** session.json, by player. A file that can't be read right now is never written over. */
public final class SessionFile {
    private static final String FILE = "session.json";
    private static final long KEEP_SEC = 2 * 3600;

    private final Clock clock;
    private final Store store;
    private final Map<String, JsonObject> unsaved = new HashMap<>();

    public SessionFile(Clock clock, Store store) {
        this.clock = clock;
        this.store = store;
    }

    synchronized void put(String player, JsonObject session) {
        unsaved.put(player, session);
    }

    /** Sessions by player; empty if the file can't be read right now. */
    Optional<Map<String, JsonElement>> read() {
        var read = store.read(FILE);
        if (read.result() == Store.Result.BUSY) return Optional.empty();
        Map<String, JsonElement> out = new HashMap<>();
        JsonElement players = Json.get(Json.parse(read.text()), "players");
        if (players.isJsonObject()) {
            players.getAsJsonObject().entrySet().stream()
                    .filter(e -> e.getValue().isJsonObject())
                    .forEach(e -> out.put(e.getKey(), e.getValue()));
        }
        return Optional.of(out);
    }

    /** Writes what is waiting, on the calling thread. Another game may have a session of its own. */
    public void flush() {
        Map<String, JsonObject> mine;
        synchronized (this) {
            if (unsaved.isEmpty()) return;
            mine = new HashMap<>(unsaved);
            unsaved.clear();
        }
        if (!store.locked(() -> write(mine))) {
            synchronized (this) {
                mine.forEach(unsaved::putIfAbsent); // unless there's something newer by then
            }
        }
    }

    private boolean write(Map<String, JsonObject> mine) {
        var saved = read();
        if (saved.isEmpty()) return false;
        JsonObject players = new JsonObject();
        saved.get().forEach((name, s) -> {
            if (!mine.containsKey(name) && clock.epochSeconds() - Json.whole(s, "lastSeen") <= KEEP_SEC) players.add(name, s);
        });
        mine.forEach(players::add);
        return store.write(FILE, Json.pretty(Json.object("players", players)));
    }
}
