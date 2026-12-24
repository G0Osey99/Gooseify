package dev.gooseify.client.ui;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.gfx.Thumbnail;
import dev.gooseify.client.mixin.hud.UnopenedPackAccessor;
import net.minecraft.client.resource.pack.ResourcePacks;
import net.minecraft.client.resource.pack.ResourcePacks.UnopenedPack;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * The packs there are at the left, the ones in use at the right. They're dragged across and up and down, or clicked.
 * They load when the page is left, all at once.
 */
final class PacksPage extends OptionPage {
    private static final float ROW = 58, ICON = 40, GAP = 14;
    /** What packs for 1.8 say they're made for. */
    private static final int OURS = 1;
    private static final String HELD = "pack", LAST = "place";

    /** A pack with the mouse button down on it. It only moves once the mouse has. */
    private static final class Held {
        final UnopenedPack pack;
        /** Where it's held, from its top left. */
        final float grabX, grabY;
        /** Where the mouse was, in pixels. */
        final float startX, startY;
        boolean moved;
        /** How many rows down the packs in use it is. Below 0 if it isn't over them. */
        float row = -1;

        Held(UnopenedPack pack, float grabX, float grabY, float startX, float startY) {
            this.pack = pack;
            this.grabX = grabX;
            this.grabY = grabY;
            this.startX = startX;
            this.startY = startY;
        }
    }

    private final GooseScreen screen;
    private final ResourcePacks packs = mc.getResourcePacks();
    /** The one on top first. Minecraft keeps them the other way around. */
    private final List<UnopenedPack> used = new ArrayList<>();
    private final Map<UnopenedPack, Thumbnail> icons = new HashMap<>();
    private Thumbnail standard;
    private List<UnopenedPack> before = List.of();
    private String search = "";
    private boolean open;
    private int ticks;
    private Held held;

    PacksPage(GooseScreen screen) {
        super("Resource packs", "options.resourcepack", Icons.PACKAGE);
        this.screen = screen;
    }

    private void open() {
        open = true;
        packs.reload();
        used.clear();
        used.addAll(packs.getSelectedPacks().reversed());
        before = List.copyOf(used);
        find();
        for (UnopenedPack pack : used) screen.ui.forget(place(pack));
        screen.ui.forget(LAST);
        try {
            standard = new Thumbnail(packs.defaultPack.getIcon());
        } catch (IOException | RuntimeException e) {
            Gooseify.LOG.warn("The default resource pack has no picture", e);
        }
    }

    /** Finds packs put into the folder while this is open. */
    @Override
    void tick(Ui ui) {
        super.tick(ui);
        if (!open || ++ticks % 40 != 0) return;
        packs.reload();
        find();
    }

    /** Minecraft has another pack for a file that was changed, and none for one that's gone. */
    private void find() {
        Map<String, UnopenedPack> there = new HashMap<>();
        for (UnopenedPack pack : packs.getAvailablePacks()) there.put(pack.getName(), pack);
        used.replaceAll(pack -> there.get(pack.getName()));
        used.removeIf(Objects::isNull);
        if (held != null && !there.containsValue(held.pack)) held = null;
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        if (!open) open();
        Canvas c = ui.c;
        if (ui.startsTyping()) {
            ui.focus("packs+search");
            ui.scrollToTop("packs");
        }
        search = ui.field("packs+search", search, "Search packs", Icons.SEARCH, x + w - 200, y, 200, 34, 40);
        c.text(title(), x, y + 17, 20, Weight.STRONG, Theme.TEXT);
        String folder = Words.english() ? "Open folder" : Words.of("resourcePack.openFolder");
        float folderW = ui.buttonWidth(folder, Icons.FOLDER);
        if (ui.button("folder", folder, Icons.FOLDER, x + w - 208 - folderW, y, folderW, 34, Ui.Style.PLAIN, true)) GooseScreen.openFolder(packs.getDirectory().toPath());

        float top = y + 48, each = (w - GAP) / 2, right = x + each + GAP, view = h - 72 + Menu.MARGIN;
        String wanted = search.strip().toLowerCase(Locale.ROOT);
        // Not every computer lists a folder by name.
        List<UnopenedPack> others = packs.getAvailablePacks().stream().filter(pack -> !used.contains(pack) && plain(pack).contains(wanted))
                .sorted(Comparator.comparing(PacksPage::plain)).toList();

        float mx = c.localX(ui.mouseX), my = c.localY(ui.mouseY);
        if (held != null && !held.moved) held.moved = Math.hypot(ui.mouseX - held.startX, ui.mouseY - held.startY) > 4 * c.scale();
        UnopenedPack moving = held != null && held.moved ? held.pack : null;
        boolean using = moving != null && used.contains(moving);
        // Most of it has to be across, or a crooked drag up or down would take a pack out of use.
        boolean over = moving != null && (mx - held.grabX + each / 2 > right || !using && mx > right);

        c.text(Words.english() ? "Available" : Words.of("resourcePack.available.title"), x + 2, top + 8, 13, Weight.STRONG, Theme.SOFT);
        c.text(Words.english() ? "In use" : Words.of("resourcePack.selected.title"), right + 2, top + 8, 13, Weight.STRONG, Theme.SOFT);
        if (Words.english()) {
            c.right(used.size() > 1 ? "Drag to sort, the one on top wins" : "The one on top wins", right + each - 2, top + 8, 12, Weight.MEDIUM, Theme.MUTED);
            if (using && !over) c.right("Let go to stop using it", x + each - 2, top + 8, 12, Weight.MEDIUM, Theme.MUTED);
        }
        top += 24;

        available(ui, others, wanted, moving, x, top, each, view);
        inUse(ui, moving, over, right, top, each, view);
        if (moving != null) {
            row(ui, moving, mx - held.grabX, my - held.grabY, each, true, 0);
            c.border(mx - held.grabX, my - held.grabY, each, ROW - 6, 8, 1, Theme.HAIRLINE_STRONG);
        }
        if (held == null) return;
        boolean still = ui.drag(HELD, 0, 0, 0, 0);
        if (ui.releasedNow()) drop();
        else if (!still) held = null;
    }

    private void available(Ui ui, List<UnopenedPack> others, String wanted, UnopenedPack moving, float x, float top, float w, float view) {
        Canvas c = ui.c;
        ui.beginScroll("packs", x, top, w + 4, view);
        float at = top;
        for (UnopenedPack pack : others) {
            if (pack.equals(moving)) {
                slot(c, x, at, w);
            } else if (c.showing(at, ROW)) {
                boolean over = moving == null && ui.hit(x, at, w, ROW - 6);
                row(ui, pack, x, at, w, over, 0);
                if (over) mark(c, Icons.PLUS, x, at);
                hold(ui, pack, x, at, w);
            }
            at += ROW;
        }
        if (others.isEmpty()) {
            String none = !wanted.isEmpty() ? "No pack matches \u201c" + search.strip() + "\u201d" : used.isEmpty() ? "Put packs into the folder" : "All packs are in use";
            c.centred(c.fit(none, w - 16, 13, Weight.MEDIUM), x + w / 2, top + 30, 13, Weight.MEDIUM, Theme.MUTED);
        }
        ui.endScroll("packs", x, top, w + 4, view, at - top + 8);
    }

    private void inUse(Ui ui, UnopenedPack moving, boolean over, float x, float top, float w, float view) {
        Canvas c = ui.c;
        List<UnopenedPack> rest = moving == null ? used : used.stream().filter(pack -> !pack.equals(moving)).toList();
        if (over) ui.scrollAtEdges("used", top, view);
        ui.beginScroll("used", x, top, w + 14, view);
        int gap = Integer.MAX_VALUE;
        if (moving != null) held.row = over ? Math.clamp((c.localY(ui.mouseY) - held.grabY - top) / ROW, 0f, rest.size()) : -1;
        if (over) {
            gap = Math.round(held.row);
            slot(c, x, top + gap * ROW, w);
        }
        Runnable then = null;
        for (int i = 0; i < rest.size(); i++) {
            int index = i;
            UnopenedPack pack = rest.get(i);
            float at = top + ui.ease(place(pack), i >= gap ? i + 1 : i, 140) * ROW;
            if (!c.showing(at, ROW)) continue;
            boolean hover = moving == null && ui.hit(x, at, w, ROW - 6);
            row(ui, pack, x, at, w, hover, hover ? 92 : 0);
            if (hover) {
                mark(c, Icons.GRIP_VERTICAL, x, at);
                float bx = x + w - 8, by = at + 12;
                if (ui.iconButton("off+" + pack, Icons.X, "Stop using it", bx - 28, by, 28, Theme.SOFT)) then = () -> used.remove(index);
                if (i + 1 < used.size() && ui.iconButton("down+" + pack, Icons.ARROW_DOWN, "Move it down", bx - 58, by, 28, Theme.SOFT)) then = () -> Collections.swap(used, index, index + 1);
                if (i > 0 && ui.iconButton("up+" + pack, Icons.ARROW_UP, "Move it up", bx - 88, by, 28, Theme.SOFT)) then = () -> Collections.swap(used, index, index - 1);
            }
            if (then == null) hold(ui, pack, x, at, w);
        }
        int count = rest.size() + (over ? 1 : 0);
        row(ui, standard, "Default", "The look and feel of Minecraft", x, top + ui.ease(LAST, count, 140) * ROW, w, false, 0);
        if (count == 0) c.centred("Drag packs here, or click them", x + w / 2, top + ROW + 24, 13, Weight.MEDIUM, Theme.MUTED);
        ui.endScroll("used", x, top, w + 14, view, (count + 1) * ROW + 8);
        if (then != null) then.run();
    }

    // --- Dragging ---

    private void hold(Ui ui, UnopenedPack pack, float x, float y, float w) {
        if (held != null || !ui.clicked(x, y, w, ROW - 6)) return;
        ui.drag(HELD, x, y, w, ROW - 6);
        held = new Held(pack, ui.c.localX(ui.mouseX) - x, ui.c.localY(ui.mouseY) - y, ui.mouseX, ui.mouseY);
    }

    /** Letting go without having moved is a click, which starts using a pack that isn't in use. */
    private void drop() {
        Held let = held;
        held = null;
        boolean using = used.contains(let.pack);
        if (let.moved && let.row < 0) used.remove(let.pack);
        else if (let.moved && using) put(let.pack, let.row);
        else if (!using) ask(let.pack, Math.max(0, let.row));
    }

    /** Into use, or somewhere else among those in use. It slides from {@code row} to where it belongs. */
    private void put(UnopenedPack pack, float row) {
        used.remove(pack);
        used.add(Math.min(Math.round(row), used.size()), pack);
        screen.ui.forget(place(pack));
        screen.ui.ease(place(pack), row, 0);
    }

    private static String place(UnopenedPack pack) {
        return "place+" + pack;
    }

    /** Where the pack that's being dragged came from, or where it would go. */
    private static void slot(Canvas c, float x, float y, float w) {
        c.rect(x, y, w, ROW - 6, 8, Theme.SIDEBAR);
        c.border(x, y, w, ROW - 6, 8, 1, Theme.HAIRLINE_STRONG);
    }

    private static void mark(Canvas c, char icon, float x, float y) {
        c.rect(x + 7, y + 6, ICON, ICON, 5, 0xB0000000);
        c.icon(icon, x + 7 + ICON / 2, y + 6 + ICON / 2, 20, Theme.TEXT);
    }

    // --- Rows ---

    private void row(Ui ui, UnopenedPack pack, float x, float y, float w, boolean over, float buttons) {
        BufferedImage icon = ((UnopenedPackAccessor) pack).gooseify$icon();
        Thumbnail picture = icon == null ? standard : icons.computeIfAbsent(pack, p -> new Thumbnail(icon));
        int made = pack.getFormat();
        String about = made == OURS ? pack.getDescription() : made > OURS ? "Made for a newer Minecraft" : "Made for an older Minecraft";
        row(ui, picture, name(pack), made == OURS ? about : "\u00a76" + about, x, y, w, over, buttons);
    }

    private static void row(Ui ui, Thumbnail picture, String name, String about, float x, float y, float w, boolean over, float buttons) {
        Canvas c = ui.c;
        float h = ROW - 6, left = x + ICON + 18, room = w - ICON - 28 - buttons;
        c.rect(x, y, w, h, 8, over ? Theme.RAISED : Theme.CARD);
        c.border(x, y, w, h, 8, 1, Theme.HAIRLINE);
        if (picture != null) picture.draw(c, x + 7, y + 6, ICON, 5);
        c.text(c.fit(name, room, Ui.BODY, Weight.MEDIUM), left, y + h / 2 - 9, Ui.BODY, Theme.TEXT);
        c.text(c.fit(about.replace('\n', ' '), room, Ui.SMALL, Weight.MEDIUM), left, y + h / 2 + 10, Ui.SMALL, Theme.MUTED);
    }

    private static String name(UnopenedPack pack) {
        return pack.getName().replaceFirst("(?i)\\.zip$", "").strip();
    }

    /** To search and to sort by. */
    private static String plain(UnopenedPack pack) {
        return Ui.unformatted(name(pack)).toLowerCase(Locale.ROOT);
    }

    /** Asks first about a pack made for another Minecraft. */
    private void ask(UnopenedPack pack, float row) {
        if (pack.getFormat() == OURS) {
            put(pack, row);
            return;
        }
        String age = pack.getFormat() > OURS ? "new" : "old";
        screen.ask(new Sheet(Words.say("resourcePack.incompatible.confirm.title"), Words.say("resourcePack.incompatible.confirm." + age))
                .answer(Words.english() ? "Use it" : Words.of("gui.yes"), Ui.Style.ACCENT, () -> put(pack, row)).cancel());
    }

    @Override
    String leaving() {
        return open && !used.equals(before) ? "Loading resource packs" : null;
    }

    @Override
    void leave() {
        super.leave();
        if (!open) return;
        if (leaving() != null) use();
        icons.values().forEach(Thumbnail::close);
        icons.clear();
        held = null;
        if (standard != null) standard.close();
        open = false;
    }

    private void use() {
        packs.setSelectedPacks(new ArrayList<>(used.reversed()));
        options.resourcePacks.clear();
        options.incompatibleResourcePacks.clear();
        for (UnopenedPack pack : used.reversed()) {
            options.resourcePacks.add(pack.getName());
            if (pack.getFormat() != OURS) options.incompatibleResourcePacks.add(pack.getName());
        }
        options.save();
        mc.reloadResources();
        Words.forget();
        // Windows doesn't let a pack be deleted while the game has it open.
        for (UnopenedPack pack : before) if (!used.contains(pack)) pack.close();
    }

    /** They're a list to pick from, not settings. */
    @Override
    protected List<Card.Group> groups(Ui ui) {
        return List.of();
    }

    @Override
    boolean searches() {
        return true;
    }

    @Override
    boolean back() {
        if (held != null) {
            held = null;
            return true;
        }
        boolean had = !search.isEmpty();
        search = "";
        return had;
    }
}
