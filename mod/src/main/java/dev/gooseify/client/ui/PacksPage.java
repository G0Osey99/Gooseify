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
import net.minecraft.util.Utils;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The packs there are at the left, the ones in use at the right. They load when the page is left, all at once. */
final class PacksPage extends OptionPage {
    private static final float ROW = 58, ICON = 40;
    /** What packs for 1.8 say they're made for. */
    private static final int OURS = 1;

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
        used.retainAll(packs.getAvailablePacks());
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        if (!open) open();
        Canvas c = ui.c;
        if (ui.startsTyping()) {
            ui.focus("packs+search");
            ui.scrollToTop("packs");
        }
        search = ui.field("packs+search", search, "Search", Icons.SEARCH, x + w - 200, y, 200, 34, 40);
        c.text(title(), x, y + 17, 20, Weight.STRONG, Theme.TEXT);
        String folder = Words.english() ? "Open folder" : Words.of("resourcePack.openFolder");
        float folderW = ui.buttonWidth(folder, Icons.FOLDER);
        if (ui.button("folder", folder, Icons.FOLDER, x + w - 208 - folderW, y, folderW, 34, Ui.Style.PLAIN, true)) openFolder();

        float top = y + 48, each = (w - 14) / 2, right = x + each + 14, view = h - 72 + Menu.MARGIN;
        String wanted = search.strip().toLowerCase(Locale.ROOT);
        List<UnopenedPack> others = packs.getAvailablePacks().stream()
                .filter(pack -> !used.contains(pack) && Ui.unformatted(name(pack)).toLowerCase(Locale.ROOT).contains(wanted)).toList();
        c.text(Words.english() ? "Available" : Words.of("resourcePack.available.title"), x + 2, top + 8, 13, Weight.STRONG, Theme.SOFT);
        c.text(Words.english() ? "In use" : Words.of("resourcePack.selected.title"), right + 2, top + 8, 13, Weight.STRONG, Theme.SOFT);
        if (Words.english()) c.right("The one on top wins", right + each - 2, top + 8, 12, Weight.MEDIUM, Theme.MUTED);
        top += 24;

        ui.beginScroll("packs", x, top, each + 4, view);
        float at = top;
        for (UnopenedPack pack : others) {
            boolean over = ui.hit(x, at, each, ROW - 6);
            row(ui, pack, x, at, each, over, 0);
            if (over) {
                c.rect(x + 7, at + 6, ICON, ICON, 5, 0xB0000000);
                c.icon(Icons.PLUS, x + 7 + ICON / 2, at + 6 + ICON / 2, 20, Theme.TEXT);
            }
            if (ui.clicked(x, at, each, ROW - 6)) add(pack);
            at += ROW;
        }
        if (others.isEmpty()) {
            String none = !wanted.isEmpty() ? "No pack matches \u201c" + search.strip() + "\u201d" : used.isEmpty() ? "Put packs into the folder" : "All packs are in use";
            c.centred(c.fit(none, each - 16, 13, Weight.MEDIUM), x + each / 2, top + 30, 13, Weight.MEDIUM, Theme.MUTED);
        }
        ui.endScroll("packs", x, top, each + 4, view, at - top + 8);

        ui.beginScroll("used", right, top, each + 14, view);
        at = top;
        for (int i = 0; i < used.size(); i++) {
            UnopenedPack pack = used.get(i);
            boolean over = ui.hit(right, at, each, ROW - 6);
            row(ui, pack, right, at, each, over, over ? 92 : 0);
            float bx = right + each - 8, by = at + 12;
            if (over && ui.iconButton("off+" + pack, Icons.X, "Stop using it", bx - 28, by, 28, Theme.SOFT)) {
                used.remove(i);
                break;
            }
            if (over && i + 1 < used.size() && ui.iconButton("down+" + pack, Icons.ARROW_DOWN, "Move it down", bx - 58, by, 28, Theme.SOFT)) {
                used.add(i + 1, used.remove(i));
                break;
            }
            if (over && i > 0 && ui.iconButton("up+" + pack, Icons.ARROW_UP, "Move it up", bx - 88, by, 28, Theme.SOFT)) {
                used.add(i - 1, used.remove(i));
                break;
            }
            at += ROW;
        }
        row(ui, standard, "Default", "The look and feel of Minecraft", right, at, each, false, 0);
        ui.endScroll("used", right, top, each + 14, view, at + ROW - top + 8);
    }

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

    private void add(UnopenedPack pack) {
        if (pack.getFormat() == OURS) {
            used.addFirst(pack);
            return;
        }
        String age = pack.getFormat() > OURS ? "new" : "old";
        screen.ask(new Sheet(Words.say("resourcePack.incompatible.confirm.title"), Words.say("resourcePack.incompatible.confirm." + age))
                .answer(Words.english() ? "Use it" : Words.of("gui.yes"), Ui.Style.ACCENT, () -> used.addFirst(pack)).cancel());
    }

    private void openFolder() {
        String path = packs.getDirectory().getAbsolutePath();
        String program = switch (Utils.getOS()) {
            case MACOS -> "/usr/bin/open";
            case WINDOWS -> "explorer.exe";
            default -> "xdg-open";
        };
        try {
            new ProcessBuilder(program, path).start();
        } catch (IOException e) {
            Gooseify.LOG.warn("Can't open {}", path, e);
            Notices.show(Notices.Kind.BAD, "Can't open the folder", path);
        }
    }

    @Override
    String leaving() {
        return open && !used.equals(before) ? "Loading resource packs" : null;
    }

    @Override
    void leave() {
        super.leave();
        if (leaving() != null) use();
        icons.values().forEach(Thumbnail::close);
        icons.clear();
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

    @Override
    boolean clearSearch() {
        boolean had = !search.isEmpty();
        search = "";
        return had;
    }
}
