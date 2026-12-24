package dev.gooseify.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.awt.Color;
import java.util.function.BooleanSupplier;

/** A colour with opacity. It can also run through the rainbow, which players call chroma. */
public final class Colour extends Setting<Integer> {
    private final boolean opacity;
    private boolean chroma;

    public Colour(String id, String name, int initial) {
        this(id, name, initial, true);
    }

    public Colour(String id, String name, int initial, boolean opacity) {
        super(id, name, initial);
        this.opacity = opacity;
    }

    public boolean hasOpacity() {
        return opacity;
    }

    public boolean chroma() {
        return chroma;
    }

    public void setChroma(boolean on) {
        chroma = on;
    }

    @Override
    public void reset() {
        chroma = false;
        super.reset();
    }

    @Override
    public boolean isInitial() {
        return super.isInitial() && !chroma;
    }

    /** The colour to draw with now. */
    public int argb() {
        if (!chroma) return value;
        float hue = System.currentTimeMillis() % 4000 / 4000f;
        return value & 0xFF000000 | Color.HSBtoRGB(hue, 0.65f, 1) & 0xFFFFFF;
    }

    public Colour about(String text) {
        setAbout(text);
        return this;
    }

    public Colour group(String title) {
        setGroup(title);
        return this;
    }

    public Colour when(BooleanSupplier shown) {
        setShown(shown);
        return this;
    }

    @Override
    protected Integer check(Integer next) {
        return opacity ? next : next | 0xFF000000;
    }

    @Override
    public JsonElement save() {
        String hex = String.format("#%08x", value);
        if (!chroma) return new JsonPrimitive(hex);
        JsonObject object = new JsonObject();
        object.addProperty("colour", hex);
        object.addProperty("chroma", true);
        return object;
    }

    @Override
    public void load(JsonElement json) {
        chroma = json.isJsonObject();
        String hex = chroma ? json.getAsJsonObject().get("colour").getAsString() : json.getAsString();
        set(Integer.parseUnsignedInt(hex.substring(1), 16));
    }
}
