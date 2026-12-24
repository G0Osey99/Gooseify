package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.module.Modules;

import java.util.ArrayList;
import java.util.List;

/** The grid of mods, and one mod's settings when it's opened. */
final class ModsPage implements Page {
    private static final float TILE_H = 84, GAP = 12;
    private static final int COLUMNS = 3;

    private Module open;
    private String search = "";
    private Category category;
    private boolean onlyOn;

    @Override
    public String title() {
        return "Mods";
    }

    @Override
    public char icon() {
        return Icons.LAYOUT_GRID;
    }

    void show(Module module) {
        open = module;
    }

    boolean shows(Module module) {
        return open == module;
    }

    /** All of the mods, with no search or filter. */
    void home() {
        open = null;
        search = "";
        category = null;
        onlyOn = false;
    }

    /** Steps back from a mod to the grid, or clears the search. False if there was nothing to step back from. */
    boolean back() {
        if (open != null) {
            open = null;
            return true;
        }
        if (!search.isEmpty()) {
            search = "";
            return true;
        }
        return false;
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        if (open != null) detail(ui, open, x, y, w, h);
        else grid(ui, x, y, w, h);
    }

    // --- Grid ---

    private void grid(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        c.text("Mods", x, y + 17, 20, Weight.STRONG, Theme.TEXT);
        if (ui.startsTyping()) {
            ui.focus("mods+search");  // and the field takes it from here
            ui.scrollToTop("mods");
        }
        search = ui.field("mods+search", search, "Search mods", Icons.SEARCH, x + w - 240, y, 240, 34, 40);

        float cx = x, cy = y + 48;
        if (filter(ui, "All", category == null && !onlyOn, cx, cy)) {
            category = null;
            onlyOn = false;
        }
        cx += ui.chipWidth("All") + 4;
        if (filter(ui, "On", onlyOn, cx, cy)) {
            onlyOn = true;
            category = null;
        }
        cx += ui.chipWidth("On") + 4;
        for (Category each : Category.values()) {
            if (filter(ui, each.toString(), category == each, cx, cy)) {
                category = each;
                onlyOn = false;
            }
            cx += ui.chipWidth(each.toString()) + 4;
        }

        List<Module> shown = new ArrayList<>();
        for (Module module : Modules.all()) {
            boolean fits = search.isBlank() ? (category == null || module.category == category) && (!onlyOn || module.isOn()) : module.matches(search.strip());
            if (fits) shown.add(module);
        }
        float top = y + 92, view = h - 92 + Menu.MARGIN, tileW = (w - GAP * (COLUMNS - 1)) / COLUMNS;
        if (shown.isEmpty()) {
            String nothing = search.isBlank() ? "Mods you switch on appear here" : "No mod matches \u201c" + search.strip() + "\u201d";
            c.centred(nothing, x + w / 2, top + view / 2 - 60, 14, Weight.MEDIUM, Theme.MUTED);
            String label = "Search the options";
            float labelW = ui.buttonWidth(label, Icons.SETTINGS);
            if (!search.isBlank() && ui.button("options-search", label, Icons.SETTINGS, x + (w - labelW) / 2, top + view / 2 - 36, labelW, 34, Ui.Style.PLAIN, true)) {
                Menu.openOptions(OptionsWindow.Tab.GAME, search.strip());
            }
            return;
        }
        ui.beginScroll("mods", x, top, w + 14, view);
        float at = top;
        if (search.isBlank() && category == null) {
            for (Category each : Category.values()) {
                List<Module> mine = shown.stream().filter(module -> module.category == each).toList();
                if (mine.isEmpty()) continue;
                at += Card.heading(ui, each.toString(), x, at);
                at += tiles(ui, mine, x, at, tileW) + 20 - GAP;
            }
        } else {
            at += tiles(ui, shown, x, at, tileW) + 20 - GAP;
        }
        ui.endScroll("mods", x, top, w + 14, view, at - top);
    }

    /** Returns the height used, with a gap under the last row. */
    private float tiles(Ui ui, List<Module> modules, float x, float y, float tileW) {
        for (int i = 0; i < modules.size(); i++) {
            tile(ui, modules.get(i), x + i % COLUMNS * (tileW + GAP), y + i / COLUMNS * (TILE_H + GAP), tileW);
        }
        return (modules.size() + COLUMNS - 1) / COLUMNS * (TILE_H + GAP);
    }

    private boolean filter(Ui ui, String label, boolean selected, float x, float y) {
        boolean clicked = ui.chip("filter+" + label, label, selected && search.isBlank(), x, y, ui.chipWidth(label), 30);
        if (clicked) {
            search = "";
            ui.scrollToTop("mods");
        }
        return clicked;
    }

    private void tile(Ui ui, Module module, float x, float y, float w) {
        Canvas c = ui.c;
        float over = ui.ease("tile+" + module.id, ui.hit(x, y, w, TILE_H));
        float on = ui.ease("tile~" + module.id, module.isOn());
        c.rect(x, y, w, TILE_H, 10, Theme.mix(Theme.CARD, 0xFF1F1F22, over));
        c.border(x, y, w, TILE_H, 10, 1, Theme.mix(Theme.HAIRLINE, Theme.HAIRLINE_STRONG, over));
        c.icon(module.icon, x + 24, y + 25, 18, Theme.mix(Theme.MUTED, Theme.accent(), on));
        float switchX = x + w - 14 - Ui.SWITCH_W, switchY = y + 15;
        boolean before = module.isOn();
        boolean after = ui.toggle("switch+" + module.id, before, switchX, switchY);
        if (after != before) module.setOn(after);
        else if (ui.clicked(x, y, w, TILE_H)) {
            open = module;
            ui.scrollToTop("detail");
        }
        c.text(c.fit(module.name, w - 28, 14, Weight.STRONG), x + 14, y + 49, 14, Weight.STRONG, Theme.mix(0xFFC4C4C8, Theme.TEXT, on));
        c.text(c.fit(module.about, w - 28, 12, Weight.MEDIUM), x + 14, y + 67, 12, Theme.MUTED);
        if (module.blockedHere()) {
            c.icon(Icons.SHIELD_ALERT, switchX - 16, y + 25, 14, Theme.CAUTION);
            if (ui.hit(switchX - 26, y + 14, 22, 22)) ui.tip("blocked+" + module.id, "Off here: " + module.blockedReason());
        }
    }

    // --- One mod ---

    private void detail(Ui ui, Module module, float x, float y, float w, float h) {
        Canvas c = ui.c;
        if (ui.iconButton("back", Icons.CHEVRON_LEFT, "All mods", x - 6, y, 34, Theme.SOFT)) {
            open = null;
            return;
        }
        c.icon(module.icon, x + 46, y + 17, 20, module.isOn() ? Theme.accent() : Theme.MUTED);
        c.text(module.name, x + 66, y + 17, 20, Weight.STRONG, Theme.TEXT);
        boolean on = ui.toggle("switch+" + module.id, module.isOn(), x + w - Ui.SWITCH_W, y + 7);
        if (on != module.isOn()) module.setOn(on);
        if (!module.settings().isEmpty()
                && ui.iconButton("reset", Icons.ROTATE_CCW, "Put these settings back", x + w - Ui.SWITCH_W - 46, y, 34, Theme.MUTED)) {
            module.reset();
            if (module instanceof HudModule hud) hud.resetPlace();
        }

        float top = y + 46, view = h - 46 + Menu.MARGIN, at = top + 2;
        ui.beginScroll("detail", x, top, w + 14, view);
        c.text(module.about, x + 2, at + 8, 13.5f, Theme.SOFT);
        at += 32;
        if (module.blockedReason() != null) {
            c.rect(x, at, w, 38, 8, 0x14F5A524);
            c.icon(Icons.SHIELD_ALERT, x + 20, at + 19, 15, Theme.CAUTION);
            c.text(c.fit("Always off on Hypixel: " + module.blockedReason(), w - 50, 13, Weight.MEDIUM), x + 38, at + 19, 13, Theme.TEXT);
            at += 54;
        }
        if (module instanceof HudModule hud) at += preview(ui, hud, x, at, w) + 20;
        at += SettingRows.draw(ui, module.id, module.settings(), x, at, w);
        if (module.settings().isEmpty()) c.text("Nothing to set up", x + 2, at + 8, 13, Theme.MUTED);
        ui.endScroll("detail", x, top, w + 14, view, at - top + 8);
    }

    /** The HUD as it will look, with made-up content. */
    private float preview(Ui ui, HudModule hud, float x, float y, float w) {
        Canvas c = ui.c;
        if (!hud.layout(c, true)) return 0;
        float s = Math.min(hud.place.scale, Math.min((w - 40) / hud.width(), 220 / hud.height()));
        float h = Math.max(96, hud.height() * s + 40);
        c.rect(x, y, w, h, 10, 0xFF2A2C30);
        c.border(x, y, w, h, 10, 1, Theme.HAIRLINE);
        c.push(x + (w - hud.width() * s) / 2, y + (h - hud.height() * s) / 2, s, 1);
        hud.layout(c, true);
        hud.draw(c, true);
        c.pop();
        return h;
    }
}
