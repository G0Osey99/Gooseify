package dev.gooseify.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.Locale;
import java.util.function.BooleanSupplier;

/** One of an enum's values. The enum's toString is what the menu shows. */
public final class Choice<E extends Enum<E>> extends Setting<E> {
    public final E[] options;

    public Choice(String id, String name, E initial) {
        super(id, name, initial);
        options = initial.getDeclaringClass().getEnumConstants();
    }

    public boolean is(E option) {
        return value == option;
    }

    public void setIndex(int index) {
        set(options[Math.floorMod(index, options.length)]);
    }

    public Choice<E> about(String text) {
        setAbout(text);
        return this;
    }

    public Choice<E> group(String title) {
        setGroup(title);
        return this;
    }

    public Choice<E> when(BooleanSupplier shown) {
        setShown(shown);
        return this;
    }

    @Override
    public JsonElement save() {
        return new JsonPrimitive(value.name().toLowerCase(Locale.ROOT));
    }

    @Override
    public void load(JsonElement json) {
        set(Enum.valueOf(initial.getDeclaringClass(), json.getAsString().toUpperCase(Locale.ROOT)));
    }
}
