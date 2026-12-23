package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import net.minecraft.client.options.GameOptions.Option;
import net.minecraft.client.options.KeyBinding;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** The mouse, and every key Minecraft and the mods around it know. */
final class ControlsPage extends OptionPage {
    private static final float KEY_W = 130;

    private final GooseScreen screen;
    private String search = "";

    ControlsPage(GooseScreen screen) {
        super("Controls", "options.controls", Icons.KEYBOARD);
        this.screen = screen;
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        if (ui.startsTyping()) {
            ui.focus("controls+search");
            ui.scrollToTop("controls");
        }
        search = ui.field("controls+search", search, "Search", Icons.SEARCH, x + w - 240, y, 240, 34, 40);
        ui.c.text(title(), x, y + 17, 20, Weight.STRONG, Theme.TEXT);
        KeyBinding[] keys = options.keyBindings.clone();
        Arrays.sort(keys);
        String reset = Words.of("controls.resetAll");
        float resetW = ui.buttonWidth(reset, Icons.ROTATE_CCW);
        boolean different = Arrays.stream(keys).anyMatch(ControlsPage::changed);
        if (ui.button("reset", reset, Icons.ROTATE_CCW, x + w - 248 - resetW, y, resetW, 34, Ui.Style.PLAIN, different)) {
            screen.ask(new Sheet("Put every key back?", "All keys on this page go back to what Minecraft starts with. Yours are lost.")
                    .answer(reset, Ui.Style.DANGER, () -> {
                        for (KeyBinding key : keys) key.setKeyCode(key.getDefaultKeyCode());
                        KeyBinding.resetMapping();
                        changed();
                    }).cancel());
        }

        float top = y + 48, view = h - 48 + Menu.MARGIN, at = top;
        ui.beginScroll("controls", x, top, w + 14, view);
        if (search.isBlank()) {
            at += Card.draw(ui, List.of(
                    slider(ui, Option.SENSITIVITY, "", 200),
                    toggle(ui, Option.INVERT_MOUSE, ""),
                    toggle(ui, Option.TOUCHSCREEN, "")), x, at, w) + 20;
        }
        for (int i = 0; i < keys.length; ) {
            String category = keys[i].getCategory();
            List<Card.Row> rows = new ArrayList<>();
            for (; i < keys.length && keys[i].getCategory().equals(category); i++) if (matches(keys[i])) rows.add(row(ui, keys[i], keys));
            if (rows.isEmpty()) continue;
            at += Card.heading(ui, Words.of(category), x, at);
            at += Card.draw(ui, rows, x, at, w) + 20;
        }
        if (at == top) ui.c.centred("No key matches \u201c" + search.strip() + "\u201d", x + w / 2, top + view / 2 - 40, 14, Weight.MEDIUM, Theme.MUTED);
        ui.endScroll("controls", x, top, w + 14, view, at - top);
    }

    private static boolean changed(KeyBinding key) {
        return key.getKeyCode() != key.getDefaultKeyCode();
    }

    /** By its name, or by the key that's set. */
    private boolean matches(KeyBinding key) {
        String wanted = search.strip().toLowerCase(Locale.ROOT);
        return Words.of(key.getName()).toLowerCase(Locale.ROOT).contains(wanted)
                || dev.gooseify.client.setting.Key.label(key.getKeyCode()).toLowerCase(Locale.ROOT).equals(wanted);
    }

    private Card.Row row(Ui ui, KeyBinding key, KeyBinding[] all) {
        String id = "key+" + key.getName();
        List<String> same = new ArrayList<>();
        if (key.getKeyCode() != 0) {
            for (KeyBinding other : all) if (other != key && other.getKeyCode() == key.getKeyCode()) same.add(Words.of(other.getName()));
        }
        return new Card.Row(id, Words.of(key.getName()), "", KEY_W + 36, (right, mid) -> {
            float top = mid - Ui.CONTROL / 2;
            ui.keyBox(id, key.getKeyCode(), !same.isEmpty(), right - KEY_W, top, KEY_W, code -> set(key, code));
            if (!same.isEmpty() && ui.hit(right - KEY_W, top, KEY_W, Ui.CONTROL)) ui.tip(id, "Also: " + String.join(", ", same));
            if (changed(key) && ui.iconButton(id + "+reset", Icons.ROTATE_CCW, "Put this key back", right - KEY_W - 34, top, Ui.CONTROL, Theme.MUTED)) {
                set(key, key.getDefaultKeyCode());
            }
        });
    }

    private void set(KeyBinding key, int code) {
        options.setKeyCode(key, code);
        KeyBinding.resetMapping();
    }

    @Override
    boolean clearSearch() {
        boolean had = !search.isEmpty();
        search = "";
        return had;
    }
}
