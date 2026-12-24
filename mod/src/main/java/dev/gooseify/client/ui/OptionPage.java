package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.options.GameOptions;
import net.minecraft.client.options.GameOptions.Option;

import java.util.List;
import java.util.Objects;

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
        List<Card.Group> groups = groups(ui);
        reset(ui, groups, x + w, y);
        float top = y + 48, view = h - 48 + WindowScreen.MARGIN;
        ui.beginScroll("page+" + title, x, top, w + 14, view);
        ui.endScroll("page+" + title, x, top, w + 14, view, Card.groups(ui, groups, x, top, w));
    }

    /** Puts all of these back to how a new install has them. Only there if something was changed. */
    protected static void reset(Ui ui, List<Card.Group> groups, float right, float y) {
        List<Runnable> resets = groups.stream().flatMap(group -> group.rows().stream()).map(Card.Row::reset).filter(Objects::nonNull).toList();
        if (resets.isEmpty()) return;
        String label = Words.english() ? "Reset page" : Words.of("controls.reset");
        float w = ui.buttonWidth(label, Icons.ROTATE_CCW);
        if (!ui.button("reset", label, Icons.ROTATE_CCW, right - w, y, w, 34, Ui.Style.PLAIN, true)) return;
        String lost = resets.size() == 1 ? "The one setting you changed on it is lost." : "The " + resets.size() + " settings you changed on it are lost.";
        GooseScreen.askNow(new Sheet("Put this page back to default?", lost).answer(label, Ui.Style.DANGER, () -> resets.forEach(Runnable::run)).cancel());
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
        boolean on = options.getBoolean(option);
        return Card.toggle(ui, "mc+" + option.name(), Words.of(option.getName()), about, on, to -> options.set(option, 1))
                .reset(on != Defaults.on(option), () -> options.set(option, 1));
    }

    /** From one number to another, with a unit after it. */
    protected final Card.Row slider(Ui ui, Option option, String name, int from, int to, String unit, int steps) {
        float at = option.normalize(options.getFloat(option)), start = option.normalize(Defaults.of(option));
        // Rounded down, as Minecraft does. The bit extra is for what floats lose.
        String theirs = options.getAsString(option), value = (int) (from + at * (to - from) + 0.01f) + unit;
        // Minecraft has words for the ends of some. For the field of view, everyone knows the numbers.
        if (option != Option.FOV && theirs.chars().noneMatch(Character::isDigit)) value = Words.label(theirs.substring(theirs.indexOf(": ") + 1), Words.english());
        return Card.slider(ui, "mc+" + option.name(), name, "", at, steps, value, i -> from + (double) i * (to - from) / steps, next -> set(option, option.denormalize(next)))
                .reset(Math.round(at * steps) != Math.round(start * steps), () -> set(option, Defaults.of(option)));
    }

    protected final Card.Row slider(Ui ui, Option option, int from, int to, String unit, int steps) {
        return slider(ui, option, Words.of(option.getName()), from, to, unit, steps);
    }

    private void set(Option option, float to) {
        options.set(option, to);
        changed();
    }
}
