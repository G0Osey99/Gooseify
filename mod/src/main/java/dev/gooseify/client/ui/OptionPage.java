package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.options.GameOptions;
import net.minecraft.client.options.GameOptions.Option;

import java.util.List;

/** One page of {@link OptionsWindow}, with rows for Minecraft's own options. */
abstract class OptionPage implements Page {
    /** What the search found on a page, or on a part of it that {@code open} brings up. */
    record Found(String title, List<Card.Row> rows, Runnable open) {
    }

    protected final Minecraft mc = Minecraft.getInstance();
    protected final GameOptions options = mc.options;
    private final String title, key;
    private final char icon;
    private boolean unsaved;

    /** Called {@code title} in English, and in any other language what Minecraft has under {@code key}, if it has a word for it. */
    OptionPage(String title, String key, char icon) {
        this.title = title;
        this.key = key;
        this.icon = icon;
    }

    @Override
    public String title() {
        return Words.english() || key.isEmpty() ? title : Words.of(key);
    }

    @Override
    public char icon() {
        return icon;
    }

    /** Its settings, to draw them and to find them. */
    protected abstract List<Card.Group> groups(Ui ui);

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        ui.c.text(title(), x, y + 17, 20, Weight.STRONG, Theme.TEXT);
        float top = y + 48, view = h - 48 + WindowScreen.MARGIN;
        ui.beginScroll("page+" + title, x, top, w + 14, view);
        ui.endScroll("page+" + title, x, top, w + 14, view, Card.groups(ui, groups(ui), x, top, w));
    }

    /** What's here that fits a search, in the tips too if {@code deep}. One without rows can still have a title that fits. */
    List<Found> find(Ui ui, String search, boolean deep) {
        return List.of(new Found(title(), matching(groups(ui), search, deep), () -> {
        }));
    }

    protected static List<Card.Row> matching(List<Card.Group> groups, String search, boolean deep) {
        return groups.stream().flatMap(group -> group.rows().stream()).filter(row -> row.matches(search, deep)).toList();
    }

    /** Between two frames, while the window is open. */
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

    /** Whether it has a search of its own, which then gets what's typed. */
    boolean searches() {
        return false;
    }

    /** One step back within it, or out of its search. False if there's none, so Escape does something else. */
    boolean back() {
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
