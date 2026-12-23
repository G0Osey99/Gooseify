package dev.gooseify.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.options.GameOptions;
import net.minecraft.client.options.GameOptions.Option;

/** One page of {@link OptionsWindow}, with rows for Minecraft's own options. */
abstract class OptionPage implements Page {
    protected final Minecraft mc = Minecraft.getInstance();
    protected final GameOptions options = mc.options;
    private final String title, key;
    private final char icon;
    private boolean unsaved;

    /** Called {@code title} in English, and in any other language what Minecraft has under {@code key}. */
    OptionPage(String title, String key, char icon) {
        this.title = title;
        this.key = key;
        this.icon = icon;
    }

    @Override
    public String title() {
        return Words.english() ? title : Words.of(key);
    }

    @Override
    public char icon() {
        return icon;
    }

    /** Between two frames, while it's open. */
    void tick(Ui ui) {
        if (unsaved && !ui.dragging()) save();
    }

    /** What to say while {@link #leave} works. Null if it has nothing to do that takes a while. */
    String leaving() {
        return null;
    }

    /** Before another page opens or the window closes. */
    void leave() {
        if (unsaved) save();
    }

    /** Empties the search. False if there's none, so Escape does something else. */
    boolean clearSearch() {
        return false;
    }

    protected final void changed() {
        unsaved = true;
    }

    private void save() {
        unsaved = false;
        options.save();
    }

    protected final Card.Row toggle(Ui ui, Option option, String about) {
        return Card.toggle(ui, "mc+" + option.name(), Words.of(option.getName()), about, options.getBoolean(option), on -> options.set(option, 1));
    }

    protected final Card.Row slider(Ui ui, Option option, String name, String about, int steps, String value) {
        return Card.slider(ui, "mc+" + option.name(), name, about, option.normalize(options.getFloat(option)), steps, value, to -> {
            options.set(option, option.denormalize(to));
            changed();
        });
    }

    /** With the value as Minecraft writes it after the option's name. */
    protected final Card.Row slider(Ui ui, Option option, String about, int steps) {
        String all = options.getAsString(option), value = all.substring(all.indexOf(": ") + 1).strip();
        return slider(ui, option, Words.of(option.getName()), about, steps, value);
    }
}
