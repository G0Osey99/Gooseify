package dev.gooseify.client.module;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.Hud;
import dev.gooseify.client.hud.HudStyle;
import dev.gooseify.client.setting.Colour;
import dev.gooseify.client.setting.Key;
import dev.gooseify.client.setting.Setting;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.util.Keys;

/** Settings for the client itself. It has its own page and can't be switched off. */
public final class General extends Module {
    public final Colour accent = add(new Colour("accent", "Accent colour", Theme.DEFAULT_ACCENT, false).group("Look"));
    public final Slider menuSize = slider("menu-size", "Menu size", 100, 70, 150, 5).unit("%").group("Look").about("Changes when you let go. Never larger than the window");
    public final Toggle reduceMotion = toggle("reduce-motion", "Reduce motion", false).group("Look").about("Panels and switches change without moving");
    public final Toggle homeScreen = toggle("home-screen", "Gooseify home screen", true).group("Look").about("Instead of Minecraft's title screen");
    public final Toggle cleanMenus = toggle("clean-menus", "Clean menus", true).group("Look").about("Our own pause screen, options, server and world lists. Turn it off for Minecraft's, with your resource pack's buttons");
    public final Key menuKey = key("menu-key", "Open the menu", Keys.RSHIFT).group("Controls");
    public final Key editKey = key("edit-key", "Move HUDs", Key.NONE).group("Controls").about("Opens the HUD editor without going through the menu");
    public final Slider hudScale = slider("hud-scale", "Size of all HUDs", 1, 0.5, 2, 0.05).unit("\u00d7").group("HUD style");
    public final Toggle hideWithDebug = toggle("hide-with-debug", "Hide HUDs behind F3", true).group("HUD style");
    public final HudStyle hudStyle = new HudStyle("hud-", "HUD style", () -> true);

    General() {
        super("general", "Settings", "", Icons.SETTINGS, Category.UTILITY, true);
        for (Setting<?> setting : hudStyle.settings()) add(setting);
        accent.onChange(() -> Theme.setAccent(accent.get()));
    }

    public float menuScale() {
        return Hud.baseScale() * menuSize.asFloat() / 100;
    }
}
