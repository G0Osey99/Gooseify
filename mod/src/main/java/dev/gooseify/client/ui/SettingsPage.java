package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.Modules;

final class SettingsPage implements Page {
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
        if (ui.iconButton("reset", Icons.ROTATE_CCW, "Put these settings back", x + w - 34, y, 34, Theme.MUTED)) Modules.GENERAL.reset();
        float top = y + 48, view = h - 48 + Menu.MARGIN;
        ui.beginScroll("settings", x, top, w + 14, view);
        float used = SettingRows.draw(ui, "general", Modules.GENERAL.settings(), x, top, w);
        ui.endScroll("settings", x, top, w + 14, view, used + 8);
    }
}
