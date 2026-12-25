package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.replay.Replays;
import dev.gooseify.client.setting.Key;
import net.minecraft.client.Minecraft;
import net.minecraft.client.options.KeyBinding;

import java.util.ArrayList;
import java.util.List;

/** The keys for watching a replay, to look up and to change. */
final class ReplayKeys {
    private static final float ROW = 34, COLUMN = 262, KEY = 108, GAP = 28, PAD = 16;
    private static final String[][] MOUSE = {{"Look around", "Move the mouse"}, {"Get the mouse back", "Esc"}, {"See what a player saw", "Click them"},
            {"Go around a player", "Right-click them"}, {"Nearer, or fly faster", "Mouse wheel"}, {"Fly off", "Hold a movement key"}};
    static final float W = COLUMN * 2 + GAP + PAD * 2;

    private ReplayKeys() {
    }

    static float height() {
        return PAD * 2 + rows() * ROW + 17 + MOUSE.length / 2 * 26 - 4;
    }

    private static int rows() {
        return (Replays.MOD.watching().size() + 1) / 2;
    }

    static void draw(Ui ui) {
        List<Key> keys = Replays.MOD.watching();
        for (int i = 0; i < keys.size(); i++) {
            Key key = keys.get(i);
            float x = PAD + (i % 2) * (COLUMN + GAP), y = PAD + i / 2 * ROW, box = x + COLUMN - KEY;
            ui.c.text(key.name, x, y + Ui.CONTROL / 2, 13, Theme.TEXT);
            List<String> same = same(key);
            ui.keyBox("replay-key+" + key.id, key.get(), !same.isEmpty(), box, y, KEY, key::set);
            if (!same.isEmpty() && ui.hit(box, y, KEY, Ui.CONTROL)) ui.tip("replay-key?" + key.id, "Also: " + String.join(", ", same));
        }
        float y = PAD + rows() * ROW + 4;
        ui.c.hairline(PAD, y, W - PAD * 2, Theme.HAIRLINE);
        for (int i = 0; i < MOUSE.length; i++) {
            float x = PAD + (i % 2) * (COLUMN + GAP), mid = y + 20 + i / 2 * 26;
            ui.c.text(MOUSE[i][0], x, mid, 13, Theme.TEXT);
            ui.c.right(MOUSE[i][1], x + COLUMN, mid, 13, Weight.MEDIUM, Theme.SOFT);
        }
    }

    /** What else this key does while a replay is watched. */
    private static List<String> same(Key key) {
        List<String> same = new ArrayList<>();
        if (key.get() == Key.NONE) return same;
        for (KeyBinding theirs : Minecraft.getInstance().options.keyBindings) if (theirs.getKeyCode() == key.get() && works(theirs)) same.add(Words.of(theirs.getName()));
        for (Key other : Replays.MOD.watching()) if (other != key && other.matches(key.get())) same.add(other.name);
        return same;
    }

    private static List<KeyBinding> moving() {
        var options = Minecraft.getInstance().options;
        return List.of(options.forwardKey, options.backKey, options.leftKey, options.rightKey, options.jumpKey, options.sneakKey);
    }

    /** Whether this one of the game's own keys does something while a replay is watched. */
    static boolean works(KeyBinding key) {
        var options = Minecraft.getInstance().options;
        return moving().contains(key) || key == options.fullscreenKey || key == options.screenshotKey;
    }

    /** Whether it moves the camera, so that it's for nothing else there. */
    static boolean flies(int code) {
        return moving().stream().anyMatch(key -> key.getKeyCode() == code);
    }

    /** What a button does, and the key for it. */
    static String hint(String what, Key key) {
        return key.get() == Key.NONE ? what : what + " (" + Key.label(key.get()) + ")";
    }
}
