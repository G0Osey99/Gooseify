package dev.gooseify.client.hypixel;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.ui.Menu;
import dev.gooseify.client.ui.Page;
import dev.gooseify.client.ui.Ui;
import dev.gooseify.client.util.ItemIcon;
import dev.gooseify.client.util.Server;

import java.util.List;
import java.util.Locale;

/** Every game on Hypixel, a click away. */
final class PlayPage implements Page {
    private static final float CHIP = 30, GAP = 6, LABEL = 158, PAD = 12;

    private final Quickplay quickplay;
    private String search = "";

    PlayPage(Quickplay quickplay) {
        this.quickplay = quickplay;
    }

    @Override
    public String title() {
        return "Play";
    }

    @Override
    public char icon() {
        return Icons.PLAY;
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        boolean there = Server.onHypixel();
        c.text("Play", x, y + 17, 20, Weight.STRONG, Theme.TEXT);
        c.text(there ? "Click a game to join it, right click to pin it" : "Join Hypixel to use these", x, y + 46, 13, Theme.SOFT);
        if (ui.startsTyping()) {
            ui.focus("play+search");  // and the field takes it from here
            ui.scrollToTop("play");
        }
        search = ui.field("play+search", search, "Search", Icons.SEARCH, x + w - 240, y, 240, 34, 40);

        float top = y + 66, view = y + h + Menu.MARGIN - top;
        ui.beginScroll("play", x, top, w + 14, view);
        float at = top;
        List<PlayList.Mode> pinned = quickplay.pinned();
        if (search.isBlank()) {
            if (!pinned.isEmpty()) at = section(ui, "Pinned", Icons.PIN, null, pinned, pinned, true, x, at, w, there);
            List<PlayList.Mode> recent = quickplay.recent().stream().filter(m -> !pinned.contains(m)).toList();
            if (!recent.isEmpty()) at = section(ui, "Recent", Icons.HISTORY, null, recent, pinned, true, x, at, w, there);
        }
        String wanted = search.strip().toLowerCase(Locale.ROOT);
        for (PlayList.Game game : PlayList.GAMES) {
            List<PlayList.Mode> modes = game.modes().stream().filter(m -> m.matches(wanted)).toList();
            if (!modes.isEmpty()) at = section(ui, game.name(), (char) 0, game, modes, pinned, false, x, at, w, there);
        }
        if (at == top) c.centred("No game matches \u201c" + search.strip() + "\u201d", x + w / 2, top + view / 2 - 40, 14, Weight.MEDIUM, Theme.MUTED);
        ui.endScroll("play", x, top, w + 14, view, at - top + Menu.MARGIN);
    }

    /** One card: the game on the left and its modes beside it. Returns where the next one goes. */
    private float section(Ui ui, String name, char icon, PlayList.Game game, List<PlayList.Mode> modes, List<PlayList.Mode> pinned, boolean full, float x, float y, float w, boolean there) {
        Canvas c = ui.c;
        float left = x + LABEL, right = x + w - PAD;
        float end = chips(ui, null, modes, pinned, full, left, y + PAD, right, there);
        float height = end - y + PAD;
        c.rect(x, y, w, height, 10, Theme.CARD);
        c.border(x, y, w, height, 10, 1, Theme.HAIRLINE);
        float mid = y + PAD + CHIP / 2;
        if (game == null) c.icon(icon, x + PAD + 10, mid, 17, Theme.accent());
        else ItemIcon.draw(c, game.icon(), x + PAD, mid - 10, 20);
        c.text(c.fit(name, LABEL - PAD - 34, 14, Weight.STRONG), x + PAD + 30, mid, 14, Weight.STRONG, Theme.TEXT);
        chips(ui, name, modes, pinned, full, left, y + PAD, right, there);
        return y + height + 10;
    }

    /** Lays the modes out in rows. With no id it only measures. Returns where the last row ends. */
    private float chips(Ui ui, String id, List<PlayList.Mode> modes, List<PlayList.Mode> pinned, boolean full, float left, float y, float right, boolean there) {
        Canvas c = ui.c;
        float x = left;
        for (PlayList.Mode mode : modes) {
            String label = full ? mode.fullName() : mode.name();
            float w = c.width(label, 13) + 22;
            if (x + w > right && x > left) {
                x = left;
                y += CHIP + GAP;
            }
            if (id != null) chip(ui, id + "+" + mode.id(), mode, label, pinned.contains(mode), x, y, w, there);
            x += w + GAP;
        }
        return y + CHIP;
    }

    private void chip(Ui ui, String id, PlayList.Mode mode, String label, boolean pinned, float x, float y, float w, boolean there) {
        Canvas c = ui.c;
        float over = ui.ease("play~" + id, there && ui.hit(x, y, w, CHIP));
        c.rect(x, y, w, CHIP, 7, Theme.mix(Theme.RAISED, Theme.accent(), over));
        c.centred(label, x + w / 2, y + CHIP / 2, 13, Weight.MEDIUM, there ? Theme.mix(Theme.TEXT, Theme.ON_ACCENT, over) : Theme.DISABLED);
        if (pinned) c.circle(x + w - 5, y + 5, 2.5f, Theme.mix(Theme.accent(), Theme.ON_ACCENT, over));
        if (ui.rightClicked(x, y, w, CHIP)) quickplay.togglePin(mode);
        else if (there && ui.clicked(x, y, w, CHIP)) quickplay.play(mode);
    }
}
