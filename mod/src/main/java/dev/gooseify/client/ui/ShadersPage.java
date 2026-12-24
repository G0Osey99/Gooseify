package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.ui.Shaders.Entry;
import dev.gooseify.client.ui.Shaders.Kind;
import dev.gooseify.client.ui.Shaders.PackPage;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/** Shader packs in {@link VideoScreen}: one to pick, and behind it that pack's own settings, which can go many pages deep. */
final class ShadersPage {
    private static final float ROW = 44;
    static final String LOADING = "Loading shaders";

    private final GooseScreen screen;
    private final Shaders shaders = new Shaders();
    /** The pages of the pack's settings that are open, the last one on top. Empty while picking a pack. */
    private final Deque<String> way = new ArrayDeque<>();
    private int ticks, frames;
    /** What was picked, until it's known whether it works. */
    private String picked;

    ShadersPage(GooseScreen screen) throws ReflectiveOperationException {
        this.screen = screen;
    }

    /** Whether a pack's own settings are open. */
    boolean inside() {
        return !way.isEmpty();
    }

    void tick(boolean shown) throws ReflectiveOperationException {
        shaders.refresh();
        way.removeIf(id -> shaders.page(id) == null);
        if (shown && ticks++ % 40 == 0) shaders.look();
        // Cera loads it at the start of the next frame, and turns shaders off if it can't.
        if (picked == null || frames < 2) return;
        if (!shaders.current().equals(picked)) Notices.show(Notices.Kind.BAD, "This shader pack doesn't work", shaders.title(picked));
        picked = null;
    }

    /** What to say while {@link #leave} works. */
    String leaving() {
        return shaders.changed() ? LOADING : null;
    }

    /** Back to the packs. */
    void leave() {
        shaders.finish();
        way.clear();
    }

    /** One page back. */
    void back() {
        if (way.size() > 1) way.removeLast();
        else screen.later(leaving(), this::leave);
    }

    /** After something changed that can add a pack or take one away. */
    void lookNow() {
        ticks = 0;
    }

    /** Whether the shaders load again when this setting among Cera's others changes. */
    boolean reloads(VideoSettings.Row row) {
        return shaders.on() && row.id.equals("cera.depth_of_field");
    }

    // --- Drawing ---

    /** The packs, and what's the same for all of them. Returns the height used. */
    float packs(Ui ui, float x, float y, float w) {
        frames++;
        Canvas c = ui.c;
        List<String> names = shaders.names();
        boolean none = names.size() == 1;
        float at = y + Card.heading(ui, "Pack", x, y), h = (names.size() + (none ? 1 : 0)) * ROW + 8;
        c.rect(x, at, w, h, 10, Theme.CARD);
        c.border(x, at, w, h, 10, 1, Theme.HAIRLINE);
        at += 4;
        for (String name : names) {
            boolean mine = name.equals(shaders.current());
            float right = x + w - 40, mid = at + ROW / 2;
            if (mine && shaders.first() != null) {
                String label = "Pack settings";
                float buttonW = ui.buttonWidth(label, Icons.SLIDERS_HORIZONTAL);
                right -= buttonW + 8;
                if (ui.button("pack", label, Icons.SLIDERS_HORIZONTAL, right + 8, mid - 15, buttonW, 30, Ui.Style.PLAIN, true)) open(ui, shaders.first());
            }
            if (!mine && ui.hit(x + 4, at, w - 8, ROW)) c.rect(x + 4, at, w - 8, ROW, 6, Theme.RAISED);
            c.text(c.fit(shaders.title(name), right - x - SettingRows.PAD - 8, Ui.BODY, Weight.MEDIUM), x + SettingRows.PAD, mid, Ui.BODY, mine ? Theme.TEXT : Theme.SOFT);
            if (mine) c.icon(Icons.CHECK, x + w - 26, mid, 16, Theme.accent());
            if (!mine && ui.clicked(x + 4, at, w - 8, ROW)) {
                screen.later(name.equals(Shaders.OFF) ? null : LOADING, () -> {
                    shaders.use(name);
                    picked = name;
                    frames = 0;
                });
            }
            at += ROW;
        }
        if (none) {
            c.text("Put shader packs into the folder, and they show up here", x + SettingRows.PAD, at + ROW / 2, Ui.BODY, Theme.MUTED);
            at += ROW;
        }
        at += 4 + 20;
        at += Card.heading(ui, "All packs", x, at);
        return at + Card.draw(ui, rows(ui, shaders.quality), x, at, w) + 14 - y;
    }

    /** Beside the search, and only while picking a pack. */
    void folder(Ui ui, float right, float y) {
        String label = "Open folder";
        float w = ui.buttonWidth(label, Icons.FOLDER);
        if (ui.button("folder", label, Icons.FOLDER, right - w, y, w, 34, Ui.Style.PLAIN, true)) GooseScreen.openFolder(shaders.folder());
    }

    /** The settings for every pack that match. */
    List<Card.Row> find(Ui ui, String search) {
        return rows(ui, shaders.quality.stream().filter(each -> each.matches(search)).toList());
    }

    /** The open page of the pack's own settings, under and beside the search. */
    void settings(Ui ui, String search, float x, float y, float w, float h) {
        frames++;
        Canvas c = ui.c;
        PackPage page = shaders.page(way.getLast());
        if (page == null) return;
        boolean first = page == shaders.first();
        if (ui.iconButton("back", Icons.CHEVRON_LEFT, "Back", x - 6, y + 1, 32, Theme.SOFT)) back();
        String reset = first ? "Reset all" : "Reset page";
        float resetW = ui.buttonWidth(reset, Icons.ROTATE_CCW), resetX = x + w - 248 - resetW;
        if (ui.button("reset", reset, Icons.ROTATE_CCW, resetX, y, resetW, 34, Ui.Style.PLAIN, true)) page.reset().run();
        c.text(c.fit(first ? shaders.title(shaders.current()) : page.title(), resetX - x - 44, 20, Weight.STRONG), x + 32, y + 17, 20, Weight.STRONG, Theme.TEXT);

        boolean changed = shaders.changed();
        float top = y + 48, view = h - 48 + (changed ? -56 : WindowScreen.MARGIN), at = top;
        String id = search.isBlank() ? scroll(page) : "video";
        ui.beginScroll(id, x, top, w + 14, view);
        if (search.isBlank()) {
            for (List<Entry> group : page.groups()) at += Card.draw(ui, rows(ui, group), x, at, w) + 14;
        } else {
            for (Map.Entry<PackPage, List<Entry>> found : shaders.find(search.strip()).entrySet()) {
                at += Card.heading(ui, found.getKey() == shaders.first() ? shaders.title(shaders.current()) : found.getKey().title(), x, at);
                at += Card.draw(ui, rows(ui, found.getValue()), x, at, w) + 20;
            }
            if (at == top) c.centred("No setting of this pack matches \u201c" + search.strip() + "\u201d", x + w / 2, top + view / 2 - 40, 14, Weight.MEDIUM, Theme.MUTED);
        }
        ui.endScroll(id, x, top, w + 14, view, at - top + 8);
        // Under the settings: over them it would push them away from under the mouse.
        if (changed) bar(ui, x, y + h - 44, w);
    }

    private void bar(Ui ui, float x, float y, float w) {
        Canvas c = ui.c;
        c.rect(x, y, w, 48, 10, Theme.CARD);
        c.border(x, y, w, 48, 10, 1, Theme.HAIRLINE);
        c.icon(Icons.INFO, x + 22, y + 24, 15, Theme.accent());
        c.text("Changes show once the shaders load again", x + 40, y + 24, 13, Theme.TEXT);
        float applyW = ui.buttonWidth("Apply", (char) 0), undoW = ui.buttonWidth("Undo", (char) 0), right = x + w - 9;
        if (ui.button("apply", "Apply", right - applyW, y + 9, applyW, 30, Ui.Style.ACCENT)) screen.later(LOADING, shaders::finish);
        if (ui.button("undo", "Undo", right - applyW - 8 - undoW, y + 9, undoW, 30, Ui.Style.PLAIN)) shaders.undo();
    }

    private static String scroll(PackPage page) {
        return "pack+" + page.id();
    }

    private void open(Ui ui, PackPage page) {
        // A pack can have a page that leads to itself.
        if (page.id().equals(way.peekLast())) return;
        way.addLast(page.id());
        ui.scrollToTop(scroll(page));
    }

    private List<Card.Row> rows(Ui ui, List<Entry> entries) {
        List<Card.Row> rows = new ArrayList<>();
        for (Entry entry : entries) rows.add(row(ui, entry));
        return rows;
    }

    private Card.Row row(Ui ui, Entry entry) {
        int at = entry.at(), last = entry.count - 1;
        String id = "shaders+" + entry.id;
        Card.Row row = switch (entry.kind) {
            case TOGGLE -> Card.toggle(ui, id, entry.name, entry.about, at == 1, on -> entry.set(on ? 1 : 0));
            case CHOICE -> Card.choice(ui, id, entry.name, entry.about, entry.labels(), at, to -> {
                if (entry.reloads) screen.later(shaders.on() ? LOADING : null, () -> entry.set(to));
                else entry.set(to);
            });
            case SLIDER -> Card.slider(ui, id, entry.name, entry.about, Math.min(1, (float) at / last), last, entry.text(), to -> entry.set(Math.round(to * last)));
            case PAGE -> Card.link(ui, id, entry.name, entry.about, () -> open(ui, entry.opens));
            case FIXED -> Card.fixed(ui, id, entry.name, entry.about, entry.text());
        };
        return row.tip(entry.kind == Kind.SLIDER ? (entry.tip + "\nThe left and right arrow keys move it one step.").strip() : entry.tip);
    }
}
