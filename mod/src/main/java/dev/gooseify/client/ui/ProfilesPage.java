package dev.gooseify.client.ui;

import dev.gooseify.client.config.Config;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.core.stats.GameMode;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.List;

/** Sets of mods and HUD places to switch between, share and import. */
final class ProfilesPage implements Page {
    private static final float ROW = 52;

    private String name = "";
    private String renaming, renameTo = "";
    private String deleting;

    @Override
    public String title() {
        return "Profiles";
    }

    @Override
    public char icon() {
        return Icons.LAYERS;
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        c.text("Profiles", x, y + 17, 20, Weight.STRONG, Theme.TEXT);
        c.text("Each one keeps its own mods, settings and HUD places", x, y + 46, 13, Theme.SOFT);
        float importW = ui.buttonWidth("Import", Icons.CLIPBOARD);
        if (ui.button("import", "Import", Icons.CLIPBOARD, x + w - importW, y, importW, 34, Ui.Style.PLAIN, true)) {
            String problem = Config.importShared(Screen.getClipboard(), "Imported");
            if (problem == null) Notices.show(Notices.Kind.GOOD, "Profile imported", Config.profile());
            else Notices.show(Notices.Kind.BAD, "Nothing imported", problem);
        }
        if (ui.hit(x + w - importW, y, importW, 34)) ui.tip("import?", "Reads a shared profile from the clipboard");

        float at = y + 70;
        name = ui.field("new-profile", name, "Name a new profile", Icons.PLUS, x, at, w - 132, 36, 32);
        String wanted = name.strip();
        boolean usable = Config.valid(wanted) && !Config.exists(wanted);
        if (ui.button("create", "Save as new", (char) 0, x + w - 120, at, 120, 36, Ui.Style.ACCENT, usable)) {
            Config.saveAs(wanted);
            name = "";
        }
        if (!wanted.isEmpty() && !usable) {
            c.text(Config.exists(wanted) ? "There's already a profile with this name" : "Use letters, numbers and spaces", x + 2, at + 50, 12, Theme.CAUTION);
        }
        at += 64;

        float view = y + h + Menu.MARGIN - at;
        List<String> profiles = Config.profiles();
        ui.beginScroll("profiles", x, at, w + 14, view);
        float listH = profiles.size() * ROW;
        c.rect(x, at, w, listH, 10, Theme.CARD);
        c.border(x, at, w, listH, 10, 1, Theme.HAIRLINE);
        for (int i = 0; i < profiles.size(); i++) row(ui, profiles.get(i), x, at + i * ROW, w, i > 0);
        float byGame = games(ui, profiles, x, at + listH + 24, w);
        ui.endScroll("profiles", x, at, w + 14, view, listH + 24 + byGame + 24);
    }

    /** Which profile each game on Hypixel changes to. Returns the height used. */
    private static float games(Ui ui, List<String> profiles, float x, float y, float w) {
        float h = Card.heading(ui, "Change with the game", x, y);
        ui.c.text("On Hypixel, and back to the one you had when you leave", x + 2, y + h + 4, 12, Theme.MUTED);
        h += 22;
        List<String> names = new ArrayList<>(profiles);
        names.addFirst("No change");
        String[] labels = names.toArray(String[]::new);
        List<Card.Row> rows = new ArrayList<>();
        for (GameMode game : GameMode.values()) {
            String chosen = Config.profileFor(game);
            int at = chosen == null ? 0 : 1 + Math.max(-1, profiles.indexOf(chosen));
            rows.add(Card.choice(ui, "game+" + game.id(), game.title(), "", labels, at, i -> Config.profileFor(game, i == 0 ? null : labels[i])));
        }
        return h + Card.draw(ui, rows, x, y + h, w);
    }

    private void row(Ui ui, String profile, float x, float y, float w, boolean line) {
        Canvas c = ui.c;
        boolean current = profile.equals(Config.profile());
        float mid = y + ROW / 2, right = x + w - 10;
        if (line) c.hairline(x + 14, y, w - 28, Theme.HAIRLINE);
        c.icon(current ? Icons.CIRCLE_CHECK : Icons.CIRCLE, x + 24, mid, 17, current ? Theme.accent() : Theme.DISABLED);

        if (profile.equals(renaming)) {
            renameTo = ui.field("rename", renameTo, "Name", (char) 0, x + 42, mid - 15, 240, 30, 32);
            String wanted = renameTo.strip();
            boolean usable = wanted.equals(profile) || Config.valid(wanted) && !Config.exists(wanted);
            if (ui.button("rename+ok", "Rename", (char) 0, x + 292, mid - 15, 84, 30, Ui.Style.ACCENT, usable)) {
                if (!wanted.equals(profile)) Config.rename(wanted);
                renaming = null;
            }
            if (ui.button("rename+no", "Cancel", x + 382, mid - 15, 74, 30, Ui.Style.QUIET)) renaming = null;
            return;
        }
        c.text(profile, x + 44, mid, 14, current ? Weight.STRONG : Weight.MEDIUM, Theme.TEXT);
        if (profile.equals(deleting)) {
            if (ui.button("delete+ok", "Delete", right - 84, mid - 15, 84, 30, Ui.Style.DANGER)) {
                Config.delete(profile);
                deleting = null;
            }
            if (ui.button("delete+no", "Keep", right - 164, mid - 15, 72, 30, Ui.Style.QUIET)) deleting = null;
            return;
        }
        if (current) {
            if (ui.iconButton("share+" + profile, Icons.COPY, "Copy to share", right - 32, mid - 16, 32, Theme.MUTED)) {
                Screen.setClipboard(Config.share());
                Notices.show(Notices.Kind.GOOD, "Profile copied", "Paste it to a friend; they press Import");
            }
            if (ui.iconButton("rename+" + profile, Icons.PENCIL, "Rename", right - 68, mid - 16, 32, Theme.MUTED)) {
                renaming = profile;
                renameTo = profile;
                ui.focus("rename");
            }
        } else {
            if (ui.iconButton("delete+" + profile, Icons.TRASH_2, "Delete", right - 32, mid - 16, 32, Theme.MUTED)) deleting = profile;
            else if (ui.button("use+" + profile, "Use", right - 104, mid - 15, 64, 30, Ui.Style.PLAIN)) Config.switchTo(profile);
        }
    }
}
