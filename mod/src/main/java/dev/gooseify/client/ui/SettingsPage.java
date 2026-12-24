package dev.gooseify.client.ui;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.setting.Setting;

import java.util.List;

/** Gooseify's own settings, a group at a time. */
final class SettingsPage implements Page {
    private static final String KEYS = "Controls";

    private String group = "";

    @Override
    public String title() {
        return "Settings";
    }

    @Override
    public char icon() {
        return Icons.SETTINGS;
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        ui.c.text("Settings", x, y + 17, 20, Weight.STRONG, Theme.TEXT);
        List<String> groups = Modules.GENERAL.settings().stream().map(Setting::group).distinct().toList();
        if (!groups.contains(group)) group = groups.getFirst();
        float cx = x;
        for (String each : groups) {
            float chipW = ui.chipWidth(each);
            if (ui.chip("settings+" + each, each, each.equals(group), cx, y + 48, chipW, 30)) group = each;
            cx += chipW + 4;
        }
        List<Setting<?>> shown = Modules.GENERAL.settings().stream().<Setting<?>>map(each -> each).filter(each -> each.group().equals(group)).toList();
        SettingRows.reset(ui, "\u201c" + group + "\u201d", Modules.GENERAL, shown, null, x + w, y);

        float top = y + 92, view = h - 92 + Menu.MARGIN, at = top;
        ui.beginScroll("settings+" + group, x, top, w + 14, view);
        at += SettingRows.card(ui, "general", shown, x, at, w) + 20;
        if (group.equals(KEYS)) {
            Card.Row all = Card.link(ui, "all-keys", "Every other key", "Minecraft's and the mods' keys are all in the options", () -> Menu.openOptions(OptionsWindow.Tab.CONTROLS, ""));
            at += Card.draw(ui, List.of(all), x, at, w) + 20;
        }
        Card.Row help = Card.button(ui, "discord", "Help", "Ask us and other players on Discord, or tell us about a problem", "Open Discord", () -> GooseScreen.openLink(Gooseify.DISCORD));
        at += Card.draw(ui, List.of(help), x, at, w) + 20;
        ui.endScroll("settings+" + group, x, top, w + 14, view, at - top);
    }
}
