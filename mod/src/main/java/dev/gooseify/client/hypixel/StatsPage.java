package dev.gooseify.client.hypixel;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hypixel.ApiKeys.Service;
import dev.gooseify.client.ui.Menu;
import dev.gooseify.client.ui.Notices;
import dev.gooseify.client.ui.Page;
import dev.gooseify.client.ui.Ui;
import dev.gooseify.core.data.Encounter;
import dev.gooseify.core.data.Note;
import dev.gooseify.core.game.GooseifyCore;
import dev.gooseify.core.stats.Health;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Keys for the stats services, and what Gooseify remembers about players. */
final class StatsPage implements Page {
    private static final String[] TABS = {"Keys", "Notes", "Met before", "Backups"};
    private static final String[] MARKS = {"Note", "Avoid", "Good"};
    private static final float ROW = 50;
    private static final int MOST_MET = 200;

    private int tab;
    private final Map<Service, String> typed = new EnumMap<>(Service.class);
    private String search = "", noteName = "", noteText = "";
    private int noteMark;
    private boolean clearing;
    private volatile List<String> backups;

    @Override
    public String title() {
        return "Stats";
    }

    @Override
    public char icon() {
        return Icons.CHART_NO_AXES_COLUMN;
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        GooseifyCore core = StatsEngine.core();
        c.text("Stats", x, y + 17, 20, Weight.STRONG, Theme.TEXT);
        int next = ui.segments("stats-tabs", TABS, tab, x + w - 380, y + 3, 380);
        if (next != tab) {
            tab = next;
            search = "";
            clearing = false;
            backups = null;
        }
        if (core == null) return;
        float top = y + 58, left = h - 58;
        switch (tab) {
            case 0 -> keys(ui, core, x, top, w);
            case 1 -> notes(ui, core, x, top, w, left);
            case 2 -> met(ui, core, x, top, w, left);
            default -> backups(ui, core, x, top, w);
        }
    }

    // --- Keys ---

    private void keys(Ui ui, GooseifyCore core, float x, float y, float w) {
        Canvas c = ui.c;
        float rowH = 62;
        c.rect(x, y, w, rowH * Service.values().length, 10, Theme.CARD);
        c.border(x, y, w, rowH * Service.values().length, 10, 1, Theme.HAIRLINE);
        for (Service service : Service.values()) {
            float mid = y + rowH / 2, right = x + w - 14;
            if (service.ordinal() > 0) c.hairline(x + 14, y, w - 28, Theme.HAIRLINE);
            float nameW = c.text(service.title, x + 14, mid - 9, Ui.BODY, Theme.TEXT);
            status(ui, service, health(core, service), x + 14 + nameW + 12, mid - 9);
            c.text(service.site.isEmpty() ? service.about : service.about + ". Get one at " + service.site, x + 14, mid + 11, Ui.SMALL, Theme.MUTED);

            String saved = ApiKeys.get(service), now = typed.getOrDefault(service, saved);
            boolean changed = !now.strip().equals(saved);
            float fieldW = 210;
            String text = ui.field("key+" + service, now, "Paste your key", (char) 0, right - fieldW - 74, mid - 15, fieldW, 30, 80, true);
            if (!text.equals(now)) typed.put(service, text);
            if (ui.button("key-save+" + service, "Save", (char) 0, right - 64, mid - 15, 64, 30, changed ? Ui.Style.ACCENT : Ui.Style.PLAIN, changed)) {
                ApiKeys.set(service, now);
                typed.remove(service);
                if (!now.isBlank()) StatsEngine.tryKeys();
                Notices.show(Notices.Kind.GOOD, now.isBlank() ? service.title + " key removed" : service.title + " key saved", "");
            }
            y += rowH;
        }
        c.text(Dpapi.available() ? "Windows encrypts your keys. They're never part of a profile you share"
                : "Your keys are in a file only your account can open. They're never part of a profile you share", x + 2, y + 22, Ui.SMALL, Theme.MUTED);
        y += 48;
        if (ui.button("again", "Look everyone up again", Icons.REFRESH_CW, x, y, ui.buttonWidth("Look everyone up again", Icons.REFRESH_CW), 34, Ui.Style.PLAIN, true)) {
            core.hypixel().clearCache();
            Notices.show(Notices.Kind.GOOD, "Saved stats forgotten", "Players are looked up afresh");
        }
        float at = x + ui.buttonWidth("Look everyone up again", Icons.REFRESH_CW) + 10;
        if (ui.button("session", "Start a new session", Icons.TIMER, at, y, ui.buttonWidth("Start a new session", Icons.TIMER), 34, Ui.Style.PLAIN, core.snapshot().session().ready())) {
            core.resetSession();
            Notices.show(Notices.Kind.GOOD, "New session started", "");
        }
    }

    private static Health health(GooseifyCore core, Service service) {
        if (service == Service.HYPIXEL) return core.hypixel().health();
        return core.hypixel().serviceStatus().stream().filter(s -> s.name().equalsIgnoreCase(service.title)).findFirst().map(s -> s.health()).orElse(Health.OFF);
    }

    private static void status(Ui ui, Service service, Health health, float x, float y) {
        String text = switch (health.level()) {
            case OFF -> ApiKeys.get(service).isEmpty() ? "" : "Saved";
            case WORKING -> "Working";
            case CHECKING -> "Not tried yet";
            case TROUBLE -> "Not answering";
            case REFUSED -> "Refused this key";
        };
        int colour = switch (health.level()) {
            case OFF, CHECKING -> Theme.MUTED;
            case WORKING -> Theme.GOOD;
            case TROUBLE -> Theme.CAUTION;
            case REFUSED -> Theme.BAD;
        };
        if (text.isEmpty()) return;
        ui.c.circle(x + 3, y, 3, colour);
        float textW = ui.c.text(text, x + 12, y, Ui.SMALL, colour);
        if (!health.error().isEmpty() && ui.hit(x, y - 10, textW + 12, 20)) ui.tip("health+" + service, health.error());
    }

    // --- Notes ---

    private void notes(Ui ui, GooseifyCore core, float x, float y, float w, float h) {
        Canvas c = ui.c;
        noteName = ui.field("note-name", noteName, "Player", Icons.USER, x, y, 170, 34, 16);
        noteMark = ui.segments("note-mark", MARKS, noteMark, x + 180, y + 3, 180);
        noteText = ui.field("note-text", noteText, "What to remember", (char) 0, x + 370, y, w - 370 - 84, 34, 100);
        boolean usable = noteName.strip().matches("\\w{1,16}") && (noteMark > 0 || !noteText.isBlank());
        if (ui.button("note-save", "Save", (char) 0, x + w - 74, y, 74, 34, Ui.Style.ACCENT, usable)) {
            core.notes().set(Note.of(noteName.strip(), Note.Mark.values()[noteMark], noteText.strip()));
            clearNote();
        }
        y += 50;
        search = ui.field("note-search", search, "Search your notes", Icons.SEARCH, x, y, w, 34, 40);
        y += 46;
        List<Note> notes = core.notes().all(search);
        if (notes.isEmpty()) {
            empty(ui, Icons.PENCIL, search.isEmpty() ? "No notes yet" : "No note matches", "A note shows as a tag beside the player whenever you meet them", x, y, w);
            return;
        }
        list(ui, "notes", x, y, w, h - 96, notes, (note, rowY) -> {
            float mid = rowY + ROW / 2, right = x + w - 10;
            int colour = note.mark() == Note.Mark.AVOID ? Theme.BAD : note.mark() == Note.Mark.GOOD ? Theme.GOOD : Theme.SOFT;
            c.text(note.name(), x + 14, mid, 14, Theme.TEXT);
            c.text(MARKS[note.mark().ordinal()], x + 180, mid, 13, colour);
            c.text(c.fit(note.text(), w - 250 - 170, 13, Weight.MEDIUM), x + 240, mid, 13, Theme.SOFT);
            c.right(ago(note.at()), right - 80, mid, Ui.SMALL, Weight.MEDIUM, Theme.MUTED);
            if (ui.iconButton("note-edit+" + note.name(), Icons.PENCIL, "Change", right - 68, mid - 16, 32, Theme.MUTED)) edit(note);
            if (ui.iconButton("note-delete+" + note.name(), Icons.TRASH_2, "Delete", right - 34, mid - 16, 32, Theme.MUTED)) core.notes().remove(note);
        });
    }

    private void edit(Note note) {
        noteName = note.name();
        noteMark = note.mark().ordinal();
        noteText = note.text();
    }

    private void clearNote() {
        noteName = noteText = "";
        noteMark = 0;
    }

    // --- Met before ---

    private void met(Ui ui, GooseifyCore core, float x, float y, float w, float h) {
        Canvas c = ui.c;
        int count = core.encounters().count();
        float clearW = 150;
        search = ui.field("met-search", search, count == 1 ? "Search 1 player" : "Search " + count + " players", Icons.SEARCH, x, y, w - clearW * (clearing ? 2 : 1) - 10, 34, 40);
        if (clearing) {
            if (ui.button("met-clear-ok", "Forget them all", x + w - clearW, y, clearW, 34, Ui.Style.DANGER)) {
                core.encounters().clear();
                clearing = false;
            }
            if (ui.button("met-clear-no", "Keep", x + w - clearW * 2, y, clearW - 10, 34, Ui.Style.QUIET)) clearing = false;
        } else if (ui.button("met-clear", "Forget everyone", (char) 0, x + w - clearW, y, clearW, 34, Ui.Style.PLAIN, count > 0)) {
            clearing = true;
        }
        y += 46;
        List<Encounter> players = core.encounters().recent(search, MOST_MET);
        if (players.isEmpty()) {
            empty(ui, Icons.HISTORY, search.isEmpty() ? "Nobody yet" : "Nobody matches", "Players from your games are kept here, only on this computer", x, y, w);
            return;
        }
        list(ui, "met", x, y, w, h - 46, players, (player, rowY) -> {
            float mid = rowY + ROW / 2, right = x + w - 10;
            c.text(player.name(), x + 14, mid, 14, Theme.TEXT);
            c.text(player.games() == 1 ? "1 game" : player.games() + " games", x + 200, mid, 13, player.games() >= 3 ? Theme.CAUTION : Theme.SOFT);
            c.text(player.mode().title(), x + 310, mid, 13, Theme.SOFT);
            c.right(ago(player.last()), right - 46, mid, Ui.SMALL, Weight.MEDIUM, Theme.MUTED);
            if (ui.iconButton("met-note+" + player.name(), Icons.PENCIL, "Write a note", right - 34, mid - 16, 32, Theme.MUTED)) {
                clearNote();
                core.notes().all(player.name()).stream().filter(n -> n.name().equalsIgnoreCase(player.name())).findFirst().ifPresent(this::edit);
                noteName = player.name();
                search = "";
                tab = 1;
            }
        });
    }

    // --- Backups ---

    private void backups(Ui ui, GooseifyCore core, float x, float y, float w) {
        Canvas c = ui.c;
        if (backups == null) {
            backups = List.of();
            work(() -> {
                backups = core.backup().list();
                return null;
            });
        }
        c.text("Your notes and the players you've met, as one file", x, y + 17, 13, Theme.SOFT);
        float makeW = ui.buttonWidth("Back up now", Icons.SAVE);
        if (ui.button("backup", "Back up now", Icons.SAVE, x + w - makeW, y, makeW, 34, Ui.Style.ACCENT, true)) {
            work(() -> {
                String file = core.backup().export();
                backups = core.backup().list();
                return file.isEmpty() ? "The backup couldn't be written" : "Backed up as " + file;
            });
        }
        y += 50;
        if (backups.isEmpty()) {
            empty(ui, Icons.ARCHIVE, "No backups yet", "They're kept in the stats folder, under backups", x, y, w);
            return;
        }
        list(ui, "backups", x, y, w, ROW * 8, backups, (file, rowY) -> {
            c.icon(Icons.ARCHIVE, x + 24, rowY + ROW / 2, 16, Theme.MUTED);
            c.text(file, x + 44, rowY + ROW / 2, 13.5f, Theme.TEXT);
            if (ui.button("restore+" + file, "Restore", x + w - 94, rowY + ROW / 2 - 15, 84, 30, Ui.Style.PLAIN)) work(() -> core.backup().restore(file));
        });
    }

    /** Reads or writes files away from the game's own thread, then says what happened. */
    private static void work(Supplier<String> job) {
        Thread.startVirtualThread(() -> {
            String said = job.get();
            if (said != null) Notices.show(Notices.Kind.INFO, said, "");
        });
    }

    // --- Shared ---

    private interface Row<T> {
        void draw(T item, float y);
    }

    private static <T> void list(Ui ui, String id, float x, float y, float w, float h, List<T> items, Row<T> row) {
        Canvas c = ui.c;
        float view = h + Menu.MARGIN, listH = items.size() * ROW;
        ui.beginScroll(id, x, y, w + 14, view);
        c.rect(x, y, w, listH, 10, Theme.CARD);
        c.border(x, y, w, listH, 10, 1, Theme.HAIRLINE);
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) c.hairline(x + 14, y + i * ROW, w - 28, Theme.HAIRLINE);
            row.draw(items.get(i), y + i * ROW);
        }
        ui.endScroll(id, x, y, w + 14, view, listH + 24);
    }

    private static void empty(Ui ui, char icon, String title, String about, float x, float y, float w) {
        ui.c.icon(icon, x + w / 2, y + 70, 30, Theme.DISABLED);
        ui.c.centred(title, x + w / 2, y + 108, 15, Weight.STRONG, Theme.SOFT);
        ui.c.centred(about, x + w / 2, y + 132, 13, Weight.MEDIUM, Theme.MUTED);
    }

    private static String ago(long unixSeconds) {
        long s = Math.max(0, System.currentTimeMillis() / 1000 - unixSeconds);
        if (s < 60) return "Just now";
        if (s < 3600) return s / 60 + " min ago";
        if (s < 86400) return s / 3600 + " h ago";
        return s / 86400 == 1 ? "Yesterday" : s / 86400 + " days ago";
    }
}
