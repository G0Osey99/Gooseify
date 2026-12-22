package dev.gooseify.core.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.gooseify.core.stats.Duels;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.Playing;
import dev.gooseify.core.util.Json;
import dev.gooseify.core.util.Store;
import dev.gooseify.core.util.Text;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Executor;

/**
 * The first height you can't build at in Bed Wars and The Bridge, by map. A list comes with the client, and what
 * Hypixel refuses for being too high, or takes above it, corrects that: maps get added and changed.
 */
public final class Heights {
    private static final String FILE = "heights.json";
    /** Further than this from the list is something else, such as a block that only seemed to stay. */
    private static final int BELIEVABLE = 16;
    /** Nearly every map of The Bridge has the same one. A map's own goes by "the bridge/<map>". */
    private static final String BRIDGE = "the bridge";
    private static final int BRIDGE_LIMIT = 100;

    private final Store store;
    private final Executor executor;
    private final Map<String, Integer> listed = list();
    private final Map<String, Integer> learned = new HashMap<>();

    public Heights(Store store, Executor executor) {
        this.store = store;
        this.executor = executor;
        executor.execute(this::load);
    }

    private static Map<String, Integer> list() {
        Map<String, Integer> list = new HashMap<>();
        try (InputStream in = Heights.class.getResourceAsStream("/dev/gooseify/core/bedwars-heights.txt")) {
            new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> !l.startsWith("#") && l.contains(" = ")).forEach(l -> {
                int at = l.indexOf(" = ");
                list.put(l.substring(0, at), Integer.parseInt(l.substring(at + 3).strip()));
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        list.put(BRIDGE, BRIDGE_LIMIT);
        list.put(BRIDGE + "/bashe", BRIDGE_LIMIT + 3);
        return list;
    }

    /** What the limit goes by in this game: the map, or the game itself. "" where there isn't one worth knowing. */
    static String key(Playing playing, String map) {
        if (playing.mode() == GameMode.BEDWARS) return map;
        if (playing.mode() != GameMode.DUELS) return "";
        return switch (Duels.id(playing.duel())) {
            case "bridge" -> map.isEmpty() ? BRIDGE : BRIDGE + "/" + map;
            case "bedwars" -> map;
            default -> "";
        };
    }

    public int limit(Playing playing, String map) { return limit(key(playing, map)); }
    public void refused(Playing playing, String map, int y) { refused(key(playing, map), y); }
    public void built(Playing playing, String map, int y) { built(key(playing, map), y); }

    private void load() {
        var read = store.read(FILE);
        if (read.result() != Store.Result.OK) return;
        JsonElement saved = Json.parse(read.text());
        if (saved == null || !saved.isJsonObject()) return;
        synchronized (this) {
            // What was learned while this was being read is newer.
            for (var entry : saved.getAsJsonObject().entrySet()) {
                int height = Json.integer(saved, entry.getKey(), 0);
                if (height > 0 && height < 256) learned.putIfAbsent(entry.getKey(), height);
            }
        }
    }

    /** 0 if it isn't known. map: as the sidebar writes it. */
    synchronized int limit(String map) {
        if (map.isEmpty()) return 0;
        String key = Text.lower(map);
        Integer known = learned.get(key);
        if (known == null) known = listed.get(key);
        if (known != null) return known;
        return key.startsWith(BRIDGE + "/") ? limit(BRIDGE) : 0;
    }

    /** Hypixel wouldn't take a block at this height because of the limit, so that's no higher than this. */
    void refused(String map, int y) {
        int known = limit(map);
        if (known == 0 || y < known) learn(map, y);
    }

    /** A block at this height stayed, so the limit is above it. */
    void built(String map, int y) {
        int known = limit(map);
        if (known != 0 && y >= known) learn(map, y + 1);
    }

    private void learn(String map, int y) {
        String text;
        synchronized (this) {
            if (map.isEmpty() || y <= 0 || y > 255) return;
            String key = Text.lower(map);
            int expected = listed.getOrDefault(key, key.startsWith(BRIDGE + "/") ? BRIDGE_LIMIT : 0);
            if (expected != 0 && Math.abs(expected - y) > BELIEVABLE) return;
            learned.put(key, y);
            JsonObject json = new JsonObject();
            new TreeMap<>(learned).forEach(json::addProperty);
            text = json.toString();
        }
        executor.execute(() -> store.write(FILE, text));
    }
}
