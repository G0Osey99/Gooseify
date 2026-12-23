package dev.gooseify.client.hud;

import com.google.gson.JsonObject;

/**
 * Where a HUD sits: held to the nearest left, middle or right and top, middle or bottom of the screen, so it stays
 * put when the window changes size. Offsets are in units, inwards from the right and bottom.
 */
public final class Place {
    public static final float MIN_SCALE = 0.5f, MAX_SCALE = 3;

    /** 0 is left or top, 1 the middle, 2 right or bottom. */
    public int column, row;
    public float x, y, scale = 1;

    public Place(int column, int row, float x, float y) {
        this.column = column;
        this.row = row;
        this.x = x;
        this.y = y;
    }

    public Place copy() {
        Place place = new Place(column, row, x, y);
        place.scale = scale;
        return place;
    }

    public void set(Place other) {
        column = other.column;
        row = other.row;
        x = other.x;
        y = other.y;
        scale = other.scale;
    }

    public boolean same(Place other) {
        return column == other.column && row == other.row && x == other.x && y == other.y && scale == other.scale;
    }

    /** The left edge, for a HUD this wide on a screen this wide, all in units. Always at least partly on screen. */
    public float left(float width, float screen) {
        return resolve(column, x, width * scale, screen);
    }

    public float top(float height, float screen) {
        return resolve(row, y, height * scale, screen);
    }

    private static float resolve(int anchor, float offset, float size, float screen) {
        float at = switch (anchor) {
            case 0 -> offset;
            case 1 -> (screen - size) / 2 + offset;
            default -> screen - size - offset;
        };
        return Math.max(0, Math.min(at, screen - size));
    }

    /** Moves the top left corner here and holds on to whichever part of the screen the HUD's middle is now in. */
    public void moveTo(float left, float top, float width, float height, float screenW, float screenH) {
        float w = width * scale, h = height * scale;
        left = Math.max(0, Math.min(left, screenW - w));
        top = Math.max(0, Math.min(top, screenH - h));
        column = Math.clamp((int) ((left + w / 2) / screenW * 3), 0, 2);
        row = Math.clamp((int) ((top + h / 2) / screenH * 3), 0, 2);
        x = offset(column, left, w, screenW);
        y = offset(row, top, h, screenH);
    }

    private static float offset(int anchor, float at, float size, float screen) {
        return switch (anchor) {
            case 0 -> at;
            case 1 -> at - (screen - size) / 2;
            default -> screen - size - at;
        };
    }

    public JsonObject save() {
        JsonObject json = new JsonObject();
        json.addProperty("column", column);
        json.addProperty("row", row);
        json.addProperty("x", x);
        json.addProperty("y", y);
        json.addProperty("scale", scale);
        return json;
    }

    public void load(JsonObject json) {
        column = Math.clamp(json.get("column").getAsInt(), 0, 2);
        row = Math.clamp(json.get("row").getAsInt(), 0, 2);
        x = finite(json.get("x").getAsFloat());
        y = finite(json.get("y").getAsFloat());
        scale = Math.clamp(finite(json.get("scale").getAsFloat()), MIN_SCALE, MAX_SCALE);
    }

    private static float finite(float value) {
        return Float.isFinite(value) ? value : 0;
    }
}
