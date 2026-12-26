package dev.gooseify.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.LinkedHashMap;
import java.util.Map;

/** How loud each of some things is, whatever they turn out to be, and which are off. */
public final class Levels extends Setting<Map<String, Levels.Level>> {
    /** From 0 to 1. It's kept while it's off. */
    public record Level(double volume, boolean on) {
    }

    private static final Level FULL = new Level(1, true);
    private static final int MOST = 200;

    public Levels(String id, String name) {
        super(id, name, Map.of());
    }

    public Level of(String what) {
        return value.getOrDefault(what, FULL);
    }

    /** 0 if it's off. */
    public double volume(String what) {
        Level level = of(what);
        return level.on ? level.volume : 0;
    }

    public void put(String what, Level level) {
        if (level.equals(of(what))) return;
        Map<String, Level> next = new LinkedHashMap<>(value);
        next.remove(what);
        next.put(what, level);
        set(next);
    }

    @Override
    protected Map<String, Level> check(Map<String, Level> next) {
        Map<String, Level> checked = new LinkedHashMap<>();
        next.entrySet().stream().skip(Math.max(0, next.size() - MOST)).forEach(e -> checked.put(e.getKey(), new Level(e.getValue().volume >= 0 ? Math.min(e.getValue().volume, 1) : 1, e.getValue().on)));
        return checked;
    }

    @Override
    public JsonElement save() {
        JsonObject json = new JsonObject();
        value.forEach((what, level) -> {
            JsonObject each = new JsonObject();
            each.addProperty("volume", level.volume);
            each.addProperty("on", level.on);
            json.add(what, each);
        });
        return json;
    }

    @Override
    public void load(JsonElement json) {
        Map<String, Level> next = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> each : json.getAsJsonObject().entrySet()) {
            JsonObject level = each.getValue().getAsJsonObject();
            next.put(each.getKey(), new Level(level.get("volume").getAsDouble(), level.get("on").getAsBoolean()));
        }
        set(next);
    }
}
