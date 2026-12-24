package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.setting.Key;
import dev.gooseify.client.setting.Setting;
import net.minecraft.client.options.GameOptions.Option;
import net.minecraft.client.options.KeyBinding;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

/** The mouse and every key: Minecraft's, those of the mods around it, and our own. */
final class ControlsPage extends OptionPage {
    private static final float KEY_W = 130;
    /** The kinds of keys in the order they're looked for, with ours and the mods' before the last two. */
    private static final List<String> FIRST = Stream.of("movement", "gameplay", "inventory", "multiplayer", "ui").map(each -> "key.categories." + each).toList(),
            LAST = List.of("key.categories.misc", "key.categories.stream");

    /** One key that can be set. {@code used} is false for a mod that's off, whose key is free for something else. */
    private record Bound(String id, String category, String name, String about, int code, int initial, boolean used, Consumer<Integer> set) {
        boolean changed() {
            return code != initial;
        }
    }

    private final GooseScreen screen;

    ControlsPage(GooseScreen screen) {
        super("Controls", "options.controls", Icons.KEYBOARD);
        this.screen = screen;
    }

    private List<Bound> keys() {
        List<Bound> keys = new ArrayList<>();
        List<KeyBinding> theirs = Arrays.stream(options.keyBindings).sorted().toList();
        for (String category : FIRST) for (KeyBinding key : theirs) if (key.getCategory().equals(category)) keys.add(theirs(key));
        for (Setting<?> setting : Modules.GENERAL.settings()) if (setting instanceof Key key) keys.add(ours(Modules.GENERAL, key, key.name, key.about()));
        for (Module module : Modules.all()) {
            for (Setting<?> setting : module.settings()) {
                if (setting instanceof Key key && key.shown()) keys.add(ours(module, key, module.name, module.isOn() ? key.name : key.name + ". The mod is off"));
            }
        }
        for (KeyBinding key : theirs) if (!FIRST.contains(key.getCategory()) && !LAST.contains(key.getCategory())) keys.add(theirs(key));
        for (String category : LAST) for (KeyBinding key : theirs) if (key.getCategory().equals(category)) keys.add(theirs(key));
        return keys;
    }

    private Bound theirs(KeyBinding key) {
        // Nobody knows the mod by its name.
        String category = key.getCategory().equals("key.categories.cera") ? "Shaders" : Words.of(key.getCategory());
        return new Bound(key.getName(), category, Words.of(key.getName()), "", key.getKeyCode(), key.getDefaultKeyCode(), true, code -> {
            options.setKeyCode(key, code);
            KeyBinding.resetMapping();
        });
    }

    private static Bound ours(Module module, Key key, String name, String about) {
        return new Bound(module.id + "." + key.id, "Gooseify", name, about, key.get(), key.initial(), module.isOn(), key::set);
    }

    @Override
    protected List<Card.Group> groups(Ui ui) {
        List<Card.Group> groups = new ArrayList<>(List.of(new Card.Group("Mouse",
                slider(ui, Option.SENSITIVITY, "", 200),
                toggle(ui, Option.INVERT_MOUSE, ""),
                toggle(ui, Option.TOUCHSCREEN, ""))));
        List<Bound> keys = keys();
        Map<String, List<Card.Row>> categories = new LinkedHashMap<>();
        for (Bound key : keys) categories.computeIfAbsent(key.category, k -> new ArrayList<>()).add(row(ui, key, keys));
        categories.forEach((title, rows) -> groups.add(new Card.Group(title, false, rows)));
        return groups;
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        super.draw(ui, x, y, w, h);
        List<Bound> different = keys().stream().filter(Bound::changed).toList();
        String reset = Words.of("controls.resetAll");
        float resetW = ui.buttonWidth(reset, Icons.ROTATE_CCW);
        if (!ui.button("reset", reset, Icons.ROTATE_CCW, x + w - resetW, y, resetW, 34, Ui.Style.PLAIN, !different.isEmpty())) return;
        screen.ask(new Sheet("Put every key back?", "All keys on this page go back to how they were at first. Yours are lost.")
                .answer(reset, Ui.Style.DANGER, () -> different.forEach(key -> key.set.accept(key.initial))).cancel());
    }

    private static Card.Row row(Ui ui, Bound key, List<Bound> all) {
        String id = "key+" + key.id;
        List<String> same = new ArrayList<>();
        if (key.code != Key.NONE && key.used) {
            for (Bound other : all) if (other.used && other.code == key.code && !other.id.equals(key.id)) same.add(other.name);
        }
        return new Card.Row(id, key.name, key.about, KEY_W + 36, (right, mid) -> {
            float top = mid - Ui.CONTROL / 2;
            ui.keyBox(id, key.code, !same.isEmpty(), right - KEY_W, top, KEY_W, key.set);
            if (!same.isEmpty() && ui.hit(right - KEY_W, top, KEY_W, Ui.CONTROL)) ui.tip(id, "Also: " + String.join(", ", same));
            if (key.changed() && ui.iconButton(id + "+reset", Icons.ROTATE_CCW, "Put this key back", right - KEY_W - 34, top, Ui.CONTROL, Theme.MUTED)) {
                key.set.accept(key.initial);
            }
        }).words(key.code == Key.NONE ? "" : Key.label(key.code) + " key");
    }
}
