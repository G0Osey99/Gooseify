package dev.gooseify.client.module.pvp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A block the player wants to find again. */
public final class Waypoint {
    /** The most one world can have. */
    public static final int MOST = 100;
    public static final int NAME_LENGTH = 24;
    /** The menu's own colours, and the first ones go to new waypoints in turn. */
    public static final int[] COLOURS = {0xFF6CB4FF, 0xFFF5943B, 0xFF4CC38A, 0xFFFF7BC0, 0xFFF2D14A, 0xFFB57BFF, 0xFFF0625F, 0xFF3CC8C8, 0xFFEDEDED};
    private static final int FURTHEST = 30_000_000;

    public String name;
    public int x, y, z, colour;
    public boolean shown = true;

    /** What it says beside the name, kept because it's drawn every frame. */
    private int away = -1;
    private String awayText = "";

    public Waypoint(String name, int x, int y, int z, int colour) {
        this.name = name;
        this.x = Math.clamp(x, -FURTHEST, FURTHEST);
        this.y = Math.clamp(y, 0, 255);
        this.z = Math.clamp(z, -FURTHEST, FURTHEST);
        this.colour = colour | 0xFF000000;
    }

    String away(double blocks) {
        int now = (int) Math.round(blocks);
        if (now != away) {
            away = now;
            awayText = now + " m";
        }
        return awayText;
    }

    // --- The file ---

    /** By place, so one that can't be read costs nothing else. */
    static Map<String, List<Waypoint>> read(JsonObject file) {
        Map<String, List<Waypoint>> all = new LinkedHashMap<>();
        if (file == null) return all;
        for (Map.Entry<String, JsonElement> place : file.entrySet()) {
            if (!place.getValue().isJsonArray()) continue;
            List<Waypoint> list = new ArrayList<>();
            for (JsonElement each : place.getValue().getAsJsonArray()) {
                try {
                    JsonObject json = each.getAsJsonObject();
                    Waypoint point = new Waypoint(json.get("name").getAsString(), json.get("x").getAsInt(), json.get("y").getAsInt(), json.get("z").getAsInt(),
                            Integer.parseInt(json.get("colour").getAsString().substring(1), 16));
                    point.shown = !json.has("shown") || json.get("shown").getAsBoolean();
                    if (list.size() < MOST) list.add(point);
                } catch (RuntimeException e) {
                    // Somebody edited the file. The others are still good.
                }
            }
            if (!list.isEmpty()) all.put(place.getKey(), list);
        }
        return all;
    }

    static JsonObject write(Map<String, List<Waypoint>> all) {
        JsonObject file = new JsonObject();
        all.forEach((place, list) -> {
            if (list.isEmpty()) return;
            JsonArray points = new JsonArray();
            for (Waypoint point : list) {
                JsonObject json = new JsonObject();
                json.addProperty("name", point.name);
                json.addProperty("x", point.x);
                json.addProperty("y", point.y);
                json.addProperty("z", point.z);
                json.addProperty("colour", String.format("#%06X", point.colour & 0xFFFFFF));
                json.addProperty("shown", point.shown);
                points.add(json);
            }
            file.add(place, points);
        });
        return file;
    }
}
