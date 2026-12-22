package dev.gooseify.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.Locale;
import java.util.function.BooleanSupplier;

/** A number in a range, in steps. */
public final class Slider extends Setting<Double> {
    public final double min, max, step;
    private String unit = "";

    public Slider(String id, String name, double initial, double min, double max, double step) {
        super(id, name, initial);
        this.min = min;
        this.max = max;
        this.step = step;
    }

    public float asFloat() {
        return value.floatValue();
    }

    public int asInt() {
        return (int) Math.round(value);
    }

    /** The value as the menu shows it: only the decimals the step needs, then the unit. */
    public String text() {
        int decimals = step >= 1 ? 0 : step >= 0.1 ? 1 : 2;
        return String.format(Locale.ROOT, "%." + decimals + "f", value) + unit;
    }

    public Slider unit(String suffix) {
        unit = suffix;
        return this;
    }

    public Slider about(String text) {
        setAbout(text);
        return this;
    }

    public Slider group(String title) {
        setGroup(title);
        return this;
    }

    public Slider when(BooleanSupplier shown) {
        setShown(shown);
        return this;
    }

    @Override
    protected Double check(Double next) {
        if (next.isNaN()) return initial;
        double stepped = min + Math.round((next - min) / step) * step;
        return Math.clamp(Math.round(stepped * 1e6) / 1e6, min, max);
    }

    @Override
    public JsonElement save() {
        return new JsonPrimitive(value);
    }

    @Override
    public void load(JsonElement json) {
        set(json.getAsDouble());
    }
}
