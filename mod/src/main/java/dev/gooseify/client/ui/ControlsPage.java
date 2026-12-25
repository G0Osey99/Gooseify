package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Icons;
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
    /** The kinds of keys in the order they're looked for, with ours and the mods' before the last two. */
    private static final List<String> FIRST = Stream.of("movement", "gameplay", "inventory", "multiplayer", "ui").map(each -> "key.categories." + each).toList(),
            LAST = List.of("key.categories.misc", "key.categories.stream");

    /** One key that can be set. A mod that's off uses none in a game, so its key is free for something else. Replays can be watched with theirs off. */
    private record Bound(String id, String category, String name, String about, int code, int initial, boolean inGame, boolean inReplays, Consumer<Integer> set) {
        boolean clashes(Bound other) {
            return code != Key.NONE && code == other.code && !id.equals(other.id) && (inGame && other.inGame || inReplays && other.inReplays);
        }
    }

    ControlsPage() {
        super("Controls", "options.controls", Icons.KEYBOARD);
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
        return new Bound(key.getName(), category, Words.of(key.getName()), "", key.getKeyCode(), key.getDefaultKeyCode(), true, ReplayKeys.works(key), code -> {
            options.setKeyCode(key, code);
            KeyBinding.resetMapping();
        });
    }

    private static Bound ours(Module module, Key key, String name, String about) {
        return new Bound(module.id + "." + key.id, "Gooseify", name, about, key.get(), key.initial(), module.isOn() && key.isInGame(), key.isInReplays(), key::set);
    }

    @Override
    protected List<Card.Group> groups(Ui ui) {
        List<Card.Group> groups = new ArrayList<>(List.of(new Card.Group("Mouse",
                slider(ui, Option.SENSITIVITY, 0, 200, "%", 200),
                toggle(ui, Option.INVERT_MOUSE, ""),
                toggle(ui, Option.TOUCHSCREEN, ""))));
        List<Bound> keys = keys();
        Map<String, List<Card.Row>> categories = new LinkedHashMap<>();
        for (Bound key : keys) categories.computeIfAbsent(key.category, k -> new ArrayList<>()).add(row(ui, key, keys));
        categories.forEach((title, rows) -> groups.add(new Card.Group(title, false, rows)));
        return groups;
    }

    private static Card.Row row(Ui ui, Bound key, List<Bound> all) {
        String id = "key+" + key.id;
        List<String> same = all.stream().filter(key::clashes).map(Bound::name).toList();
        return new Card.Row(id, key.name, key.about, SettingRows.KEY_W, (right, mid) -> {
            float top = mid - Ui.CONTROL / 2;
            ui.keyBox(id, key.code, !same.isEmpty(), right - SettingRows.KEY_W, top, SettingRows.KEY_W, key.set);
            if (!same.isEmpty() && ui.hit(right - SettingRows.KEY_W, top, SettingRows.KEY_W, Ui.CONTROL)) ui.tip(id, "Also: " + String.join(", ", same));
        }).words(key.code == Key.NONE ? "" : Key.label(key.code) + " key").reset(key.code != key.initial, () -> key.set.accept(key.initial));
    }
}
