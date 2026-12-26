package dev.gooseify.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.function.BooleanSupplier;

/** A line the player types. */
public final class Text extends Setting<String> {
    public final int maxLength;
    private String placeholder = "";
    private boolean secret;

    public Text(String id, String name, String initial, int maxLength) {
        super(id, name, initial);
        this.maxLength = maxLength;
    }

    public String placeholder() {
        return placeholder;
    }

    public Text placeholder(String text) {
        placeholder = text;
        return this;
    }

    public Text about(String text) {
        setAbout(text);
        return this;
    }

    public Text group(String title) {
        setGroup(title);
        return this;
    }

    public Text when(BooleanSupplier shown) {
        setShown(shown);
        return this;
    }

    public Text everywhere() {
        setEverywhere();
        return this;
    }

    /** Shown as dots and never written to a profile file. */
    public Text secret() {
        secret = true;
        return this;
    }

    public boolean isSecret() {
        return secret;
    }

    @Override
    public boolean isPersonal() {
        return true;
    }

    @Override
    protected String check(String next) {
        return next.length() > maxLength ? next.substring(0, maxLength) : next;
    }

    @Override
    public JsonElement save() {
        return new JsonPrimitive(value);
    }

    @Override
    public void load(JsonElement json) {
        set(json.getAsString());
    }
}
