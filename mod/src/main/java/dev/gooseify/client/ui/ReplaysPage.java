package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.replay.Filming;
import dev.gooseify.client.replay.Replays;
import dev.gooseify.client.replay.Replays.Replay;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** The games that were recorded, to watch, name, keep or delete. */
final class ReplaysPage implements Page {
    private static final float ROW = 58;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm"), DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH),
            YEAR = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private boolean looked, clips;
    private Replay renaming, deleting, leaving;
    private String renameTo = "";

    @Override
    public String title() {
        return "Replays";
    }

    @Override
    public char icon() {
        return Icons.CLAPPERBOARD;
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        if (!looked) {
            looked = true;
            clips = Files.isDirectory(Filming.folder());
            Replays.look();
        }
        Canvas c = ui.c;
        List<Replay> replays = Replays.all();
        long used = replays.stream().mapToLong(Replay::size).sum();
        c.text("Replays", x, y + 17, 20, Weight.STRONG, Theme.TEXT);
        c.text(replays.isEmpty() ? "Your games, to watch again from anywhere in them" : Replays.size(used) + " of " + Replays.size(Replays.room()) + " used",
                x, y + 46, 13, Theme.SOFT);
        float folderW = ui.buttonWidth("Open folder", Icons.FOLDER), settingsW = ui.buttonWidth("Settings", Icons.SETTINGS);
        if (ui.button("replay-folder", "Open folder", Icons.FOLDER, x + w - folderW, y, folderW, 34, Ui.Style.PLAIN, true)) openFolder();
        if (ui.button("replay-settings", "Settings", Icons.SETTINGS, x + w - folderW - settingsW - 8, y, settingsW, 34, Ui.Style.PLAIN, true)) {
            Menu.openAt(Replays.MOD, null);
        }
        float clipsW = ui.buttonWidth("Clips", Icons.CLAPPERBOARD);
        if (clips && ui.button("replay-clips", "Clips", Icons.CLAPPERBOARD, x + w - folderW - settingsW - clipsW - 16, y, clipsW, 34, Ui.Style.PLAIN, true)) {
            GooseScreen.openFolder(Filming.folder());
        }

        float at = y + 70;
        if (!Replays.MOD.isOn()) at += off(ui, x, at, w);
        if (replays.isEmpty()) {
            if (Replays.MOD.isOn() && !Replays.isLooking()) {
                c.centred("No replays yet", x + w / 2, at + 80, 15, Weight.STRONG, Theme.TEXT);
                c.centred("The next game you play on a server will be here", x + w / 2, at + 104, 13, Weight.MEDIUM, Theme.SOFT);
            }
            return;
        }
        float view = y + h + Menu.MARGIN - at;
        ui.beginScroll("replays", x, at, w + 14, view);
        float listH = replays.size() * ROW;
        c.rect(x, at, w, listH, 10, Theme.CARD);
        c.border(x, at, w, listH, 10, 1, Theme.HAIRLINE);
        for (int i = 0; i < replays.size(); i++) if (c.showing(at + i * ROW, ROW)) row(ui, replays.get(i), x, at + i * ROW, w, i > 0);
        ui.endScroll("replays", x, at, w + 14, view, listH + 24);
    }

    /** Says that nothing is being recorded. Returns the height used. */
    private static float off(Ui ui, float x, float y, float w) {
        Canvas c = ui.c;
        c.rect(x, y, w, 56, 10, Theme.CARD);
        c.border(x, y, w, 56, 10, 1, Theme.HAIRLINE);
        c.text("Your games aren't being recorded", x + 16, y + 20, 14, Weight.STRONG, Theme.TEXT);
        c.text(Replays.MOD.recordsApps() ? "A replay takes 1 MB a minute, and 1 MB more for each app you hear" : "A replay takes 1 MB a minute at most, and stays on this computer", x + 16, y + 38, 12, Theme.SOFT);
        if (ui.button("replay-on", "Record my games", x + w - 156, y + 11, 140, 34, Ui.Style.ACCENT)) Replays.MOD.setOn(true);
        return 72;
    }

    private void row(Ui ui, Replay replay, float x, float y, float w, boolean line) {
        Canvas c = ui.c;
        var info = replay.info();
        String id = replay.file().getFileName().toString();
        float mid = y + ROW / 2, right = x + w - 12;
        if (line) c.hairline(x + 14, y, w - 28, Theme.HAIRLINE);
        if (renaming != null && replay.file().equals(renaming.file())) {
            renameTo = ui.field("replay-name", renameTo, "Name", (char) 0, x + 14, mid - 15, 280, 30, 48);
            if (ui.button("replay-name+ok", "Rename", x + 304, mid - 15, 84, 30, Ui.Style.ACCENT) || ui.entered()) {
                info.name = renameTo.strip();
                Replays.changed(replay);
                renaming = null;
            }
            if (ui.button("replay-name+no", "Cancel", x + 394, mid - 15, 74, 30, Ui.Style.QUIET)) renaming = null;
            return;
        }
        if (deleting != null && replay.file().equals(deleting.file())) {
            c.text("Delete this replay?", x + 16, mid, 14, Weight.STRONG, Theme.TEXT);
            if (ui.button("replay-delete+ok", "Delete", right - 84, mid - 15, 84, 30, Ui.Style.DANGER)) {
                Replays.delete(replay);
                deleting = null;
            }
            if (ui.button("replay-delete+no", "Keep", right - 164, mid - 15, 72, 30, Ui.Style.QUIET)) deleting = null;
            return;
        }
        boolean inWorld = Minecraft.getInstance().world != null;
        if (inWorld && leaving != null && replay.file().equals(leaving.file())) {
            c.text(Minecraft.getInstance().isSingleplayer() ? "Leave this world to watch it?" : "Leave the server to watch it?", x + 16, mid, 14, Weight.STRONG, Theme.TEXT);
            float leaveW = ui.buttonWidth("Leave and watch", (char) 0);
            if (ui.button("watch+ok", "Leave and watch", right - leaveW, mid - 15, leaveW, 30, Ui.Style.ACCENT)) {
                leaving = null;
                ReplayScreen.watch(replay);
            }
            if (ui.button("watch+no", "Stay", right - leaveW - 80, mid - 15, 72, 30, Ui.Style.QUIET)) leaving = null;
            return;
        }
        float room = w - 16 - 230;
        c.text(c.fit(info.title(), room, 14, Weight.STRONG), x + 16, mid - 9, 14, Weight.STRONG, Theme.TEXT);
        String about = when(info.started) + "  \u00b7  " + Replays.clock(info.length) + "  \u00b7  " + Replays.size(replay.size());
        c.text(c.fit(info.name.isEmpty() || info.game.isEmpty() ? about : about + "  \u00b7  " + info.game, room, 12, Weight.MEDIUM), x + 16, mid + 10, 12, Theme.MUTED);

        if (ui.button("watch+" + id, "Watch", Icons.PLAY, right - 92, mid - 16, 92, 32, Ui.Style.PLAIN, true)) {
            if (inWorld) leaving = replay;
            else ReplayScreen.watch(replay);
        }
        if (ui.iconButton("replay-delete+" + id, Icons.TRASH_2, "Delete", right - 132, mid - 16, 32, Theme.MUTED)) deleting = replay;
        if (ui.iconButton("replay-name+" + id, Icons.PENCIL, "Rename", right - 166, mid - 16, 32, Theme.MUTED)) {
            renaming = replay;
            renameTo = info.name;
            ui.focus("replay-name");
        }
        if (ui.iconButton("replay-keep+" + id, Icons.STAR, info.kept ? "Kept, even when room runs out. Click to change that" : "Keep it, even when room runs out",
                right - 200, mid - 16, 32, info.kept ? Theme.accent() : Theme.MUTED)) {
            info.kept = !info.kept;
            Replays.changed(replay);
        }
    }

    private static void openFolder() {
        try {
            Files.createDirectories(Replays.folder());
        } catch (IOException e) {
            Notices.show(Notices.Kind.BAD, "Can't make the folder", e.getMessage());
            return;
        }
        GooseScreen.openFolder(Replays.folder());
    }

    private static String when(long started) {
        ZonedDateTime at = Instant.ofEpochMilli(started).atZone(ZoneId.systemDefault());
        LocalDate day = at.toLocalDate(), today = LocalDate.now();
        String date = day.equals(today) ? "Today" : day.equals(today.minusDays(1)) ? "Yesterday" : (day.getYear() == today.getYear() ? DAY : YEAR).format(day);
        return date + ", " + TIME.format(at);
    }

    /** For when it's opened again: there may be new ones. */
    void again() {
        looked = false;
        renaming = deleting = leaving = null;
    }
}
