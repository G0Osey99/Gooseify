package dev.gooseify.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.function.BooleanSupplier;

public final class Toggle extends Setting<Boolean> {
    public Toggle(String id, String name, boolean initial) {
        super(id, name, initial);
    }

    public boolean on() {
        return value;
    }

    /** Switched off once, it's off whichever profile a game changes to. */
    public Toggle everywhere() {
        setEverywhere();
        return this;
    }

    public Toggle about(String text) {
        setAbout(text);
        return this;
    }

    public Toggle group(String title) {
        setGroup(title);
        return this;
    }

    public Toggle when(BooleanSupplier shown) {
        setShown(shown);
        return this;
    }

    @Override
    public JsonElement save() {
        return new JsonPrimitive(value);
    }

    @Override
    public void load(JsonElement json) {
        set(json.getAsBoolean());
    }
}
