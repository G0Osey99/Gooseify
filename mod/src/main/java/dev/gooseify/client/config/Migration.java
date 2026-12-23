package dev.gooseify.client.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.Map;

/** Brings a profile from an older version up to date before it's loaded, so a change of ours isn't a change to the player's. */
final class Migration {
    /** 2: two mods for stats became part of Player list and Nametags, and the scoreboard follows the HUD style. */
    static final int VERSION = 2;

    /** The scoreboard's own look in version 1, and what each is called now. */
    private static final Map<String, JsonPrimitive> SCOREBOARD = Map.of("background", new JsonPrimitive(true),
            "background-colour", new JsonPrimitive("#73101011"), "radius", new JsonPrimitive(5), "shadow", new JsonPrimitive(false));
    private static final Map<String, String> SCOREBOARD_NOW = Map.of("background", "style-panel", "background-colour", "style-background",
            "radius", "style-radius", "shadow", "style-shadow");

    private Migration() {
    }

    static void profile(JsonObject json) {
        JsonElement version = json.get("version");
        if (version != null && version.getAsInt() >= VERSION) return;
        JsonElement modules = json.get("modules");
        if (modules == null || !modules.isJsonObject()) return;
        playerList(modules.getAsJsonObject());
        nametags(modules.getAsJsonObject());
        scoreboard(modules.getAsJsonObject());
        json.addProperty("version", VERSION);
    }

    private static void playerList(JsonObject modules) {
        JsonObject list = object(modules, "player-list"), stats = object(modules, "tab-stats");
        if (list == null && stats == null) return;
        if (list == null) modules.add("player-list", list = new JsonObject());
        boolean wasOn = on(list, false), hadStats = on(stats, true);
        JsonObject settings = settings(list);
        // What was set up but switched off mustn't come on with the stats.
        if (!wasOn && hadStats) for (String id : new String[]{"size", "header", "footer", "ping"}) settings.remove(id);
        settings.addProperty("look", hadStats ? "stats" : "plain");
        list.addProperty("on", wasOn || hadStats);
        modules.remove("tab-stats");
    }

    private static void nametags(JsonObject modules) {
        JsonObject tags = object(modules, "nametags"), stats = object(modules, "nametag-stats");
        if (tags == null && stats == null) return;
        if (tags == null) modules.add("nametags", tags = new JsonObject());
        boolean wasOn = on(tags, false), hadStats = on(stats, true);
        JsonObject settings = settings(tags);
        if (!wasOn && hadStats) for (String id : new String[]{"own", "shadow", "background"}) settings.remove(id);
        else if (wasOn && !settings.has("own")) settings.addProperty("own", true);  // what it was without saying
        if (stats != null) {
            JsonObject old = settings(stats);
            move(old, "show", settings, "stats");
            move(old, "hubs", settings, "stats-hubs");
            move(old, "own", settings, "stats-own");
        }
        if (!hadStats) settings.addProperty("stats", "none");
        tags.addProperty("on", wasOn || hadStats);
        modules.remove("nametag-stats");
    }

    /** One the player restyled keeps its whole look as a style of its own. One left alone follows the shared style. */
    private static void scoreboard(JsonObject modules) {
        JsonObject board = object(modules, "scoreboard");
        if (board == null) return;
        JsonObject settings = settings(board);
        boolean restyled = SCOREBOARD.entrySet().stream().anyMatch(e -> settings.has(e.getKey()) && !settings.get(e.getKey()).equals(e.getValue()));
        SCOREBOARD.forEach((id, before) -> {
            JsonElement value = settings.remove(id);
            if (restyled) settings.add(SCOREBOARD_NOW.get(id), value == null ? before : value);
        });
        if (restyled) settings.addProperty("own-style", true);
    }

    private static void move(JsonObject from, String id, JsonObject to, String as) {
        JsonElement value = from.get(id);
        if (value != null) to.add(as, value);
    }

    private static boolean on(JsonObject module, boolean otherwise) {
        return module == null || !module.has("on") ? otherwise : module.get("on").getAsBoolean();
    }

    private static JsonObject settings(JsonObject module) {
        JsonObject settings = object(module, "settings");
        if (settings == null) module.add("settings", settings = new JsonObject());
        return settings;
    }

    private static JsonObject object(JsonObject json, String name) {
        JsonElement value = json.get(name);
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : null;
    }
}
