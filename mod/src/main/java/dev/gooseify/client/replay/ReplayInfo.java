package dev.gooseify.client.replay;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;

/** What the first page of a replay says about the rest of it. */
public final class ReplayInfo {
    /** A moment worth finding again. At is in milliseconds from the start. */
    public record Mark(int at, String label) {
    }

    /** Another app on the computer whose sound is in it. The id is the same for an app in every replay. */
    public record App(String id, String name) {
    }

    /** As many as can be in one, however many come and go. */
    static final int MOST_APPS = 32;

    /** What the player called it, or "" for the game and map. */
    public String name = "";
    public String game = "", map = "", server = "", player = "", version = "";
    /** When it was recorded, in milliseconds since 1970. */
    public long started;
    /** In milliseconds. */
    public int length;
    /** How long the server took to answer, in milliseconds, or -1 if that isn't known. */
    public int ping = -1;
    /** Never deleted to make room. */
    public boolean kept;
    public final List<Mark> marks = new ArrayList<>();
    public final List<CameraPath.Point> path = new ArrayList<>();
    public final List<App> apps = new ArrayList<>();

    public String title() {
        if (!name.isEmpty()) return name;
        String what = game.isEmpty() ? server.isEmpty() ? "Singleplayer" : server : game;
        return map.isEmpty() ? what : what + " on " + map;
    }

    String save() {
        JsonObject json = new JsonObject();
        json.addProperty("name", name);
        json.addProperty("game", game);
        json.addProperty("map", map);
        json.addProperty("server", server);
        json.addProperty("player", player);
        json.addProperty("version", version);
        json.addProperty("started", started);
        json.addProperty("length", length);
        json.addProperty("ping", ping);
        json.addProperty("kept", kept);
        JsonArray moments = new JsonArray();
        for (Mark mark : marks) {
            JsonObject each = new JsonObject();
            each.addProperty("at", mark.at);
            each.addProperty("label", mark.label);
            moments.add(each);
        }
        json.add("marks", moments);
        JsonArray points = new JsonArray();
        path.forEach(point -> points.add(point.save()));
        json.add("path", points);
        JsonArray others = new JsonArray();
        for (App app : apps) {
            JsonObject each = new JsonObject();
            each.addProperty("id", app.id);
            each.addProperty("name", app.name);
            others.add(each);
        }
        json.add("apps", others);
        return json.toString();
    }

    /** Throws one of several runtime exceptions if it isn't what {@link #save} writes. */
    static ReplayInfo load(String text) {
        JsonObject json = new JsonParser().parse(text).getAsJsonObject();
        ReplayInfo info = new ReplayInfo();
        info.name = text(json, "name");
        info.game = text(json, "game");
        info.map = text(json, "map");
        info.server = text(json, "server");
        info.player = text(json, "player");
        info.version = text(json, "version");
        info.started = json.get("started").getAsLong();
        info.length = Math.max(0, json.get("length").getAsInt());
        // Older ones don't say.
        if (json.has("ping")) info.ping = json.get("ping").getAsInt();
        info.kept = json.get("kept").getAsBoolean();
        for (JsonElement each : json.getAsJsonArray("marks")) info.marks.add(new Mark(each.getAsJsonObject().get("at").getAsInt(), text(each.getAsJsonObject(), "label")));
        for (JsonElement each : json.getAsJsonArray("path")) info.path.add(CameraPath.Point.load(each.getAsJsonObject()));
        // Older ones have none.
        if (json.has("apps")) {
            for (JsonElement each : json.getAsJsonArray("apps")) {
                if (info.apps.size() < MOST_APPS) info.apps.add(new App(text(each.getAsJsonObject(), "id"), text(each.getAsJsonObject(), "name")));
            }
        }
        return info;
    }

    /** Short enough to draw, and without line breaks: a replay can come from someone else. */
    private static String text(JsonObject json, String key) {
        String text = json.get(key).getAsString().replaceAll("\\p{Cntrl}", "");
        return text.length() > 80 ? text.substring(0, 80) : text;
    }
}
