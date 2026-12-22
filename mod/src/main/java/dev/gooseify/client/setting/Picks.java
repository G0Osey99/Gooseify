package dev.gooseify.client.setting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** Some of a list of things, in an order the player chooses. */
public final class Picks extends Setting<List<String>> {
    public record Option(String id, String label, String about) {
    }

    public final List<Option> options;

    public Picks(String id, String name, List<Option> options, List<String> initial) {
        super(id, name, List.copyOf(initial));
        this.options = List.copyOf(options);
    }

    public boolean has(String option) {
        return value.contains(option);
    }

    public void toggle(String option) {
        List<String> next = new ArrayList<>(value);
        if (!next.remove(option)) next.add(option);
        set(next);
    }

    /** Puts one picked option where another is. */
    public void move(String option, String to) {
        List<String> next = new ArrayList<>(value);
        int target = next.indexOf(to);
        if (target < 0 || !next.remove(option)) return;
        next.add(target, option);
        set(next);
    }

    /** The picked ones in their order, then the rest. */
    public List<Option> inOrder() {
        List<Option> all = new ArrayList<>();
        for (String id : value) options.stream().filter(o -> o.id.equals(id)).forEach(all::add);
        options.stream().filter(o -> !has(o.id)).forEach(all::add);
        return all;
    }

    @Override
    protected List<String> check(List<String> next) {
        Set<String> known = new LinkedHashSet<>();
        for (String id : next) if (options.stream().anyMatch(o -> o.id.equals(id))) known.add(id);
        return List.copyOf(known);
    }

    public Picks about(String text) {
        setAbout(text);
        return this;
    }

    public Picks group(String title) {
        setGroup(title);
        return this;
    }

    public Picks when(BooleanSupplier shown) {
        setShown(shown);
        return this;
    }

    @Override
    public JsonElement save() {
        JsonArray json = new JsonArray();
        for (String id : value) json.add(new JsonPrimitive(id));
        return json;
    }

    @Override
    public void load(JsonElement json) {
        List<String> ids = new ArrayList<>();
        for (JsonElement id : json.getAsJsonArray()) ids.add(id.getAsString());
        set(ids);
    }
}
