package dev.gooseify.client.setting;

import com.google.gson.JsonElement;

import java.util.function.BooleanSupplier;

/** One value the player can change. It draws itself in the menu by its type, and is saved under its id. */
public abstract class Setting<T> {
    public final String id;
    public final String name;
    protected final T initial;
    protected T value;
    private String about = "";
    private String group = "";
    private BooleanSupplier shown = () -> true;
    private boolean everywhere;
    private Runnable changed = () -> {
    };

    protected Setting(String id, String name, T initial) {
        this.id = id;
        this.name = name;
        this.initial = initial;
        this.value = initial;
    }

    public final T get() {
        return value;
    }

    public final void set(T next) {
        T checked = check(next);
        if (checked.equals(value)) return;
        value = checked;
        changed.run();
    }

    /** Brings a value within what this setting allows. */
    protected T check(T next) {
        return next;
    }

    public void reset() {
        set(initial);
    }

    public final T initial() {
        return initial;
    }

    public boolean isInitial() {
        return value.equals(initial);
    }

    public abstract JsonElement save();

    /** Throws if the saved value makes no sense; the caller then keeps the initial one. */
    public abstract void load(JsonElement json);

    /** Typed by the player, so it isn't shared with a profile, and never taken from someone else's. */
    public boolean isPersonal() {
        return false;
    }

    /** The same in every profile, so it's in none, nor in one that's shared. */
    public final boolean isEverywhere() {
        return everywhere;
    }

    public final String about() {
        return about;
    }

    public final String group() {
        return group;
    }

    public final boolean shown() {
        return shown.getAsBoolean();
    }

    public final void onChange(Runnable action) {
        Runnable before = changed;
        changed = () -> {
            before.run();
            action.run();
        };
    }

    final void setEverywhere() {
        everywhere = true;
    }

    final void setAbout(String text) {
        about = text;
    }

    final void setGroup(String title) {
        group = title;
    }

    final void setShown(BooleanSupplier when) {
        shown = when;
    }
}
