package dev.gooseify.client.ui;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.util.Keys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.menu.options.VideoOptionsScreen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Minecraft's Video Settings, with everything the speed mods add, in our window. It opens in place of Argentum's. */
public final class VideoScreen extends WindowScreen {
    private static final String REPLACES = "dev.rdh.argentum.impl.gui.VideoOptionsScreen";

    /** By a page's id. */
    private static final Map<String, Character> ICONS = Map.ofEntries(
            Map.entry("general", Icons.SLIDERS_HORIZONTAL),
            Map.entry("quality", Icons.SPARKLES),
            Map.entry("performance", Icons.GAUGE),
            Map.entry("world", Icons.EARTH),
            Map.entry("environment", Icons.CLOUD_SUN),
            Map.entry("entities", Icons.USERS),
            Map.entry("particles", Icons.FLAME),
            Map.entry("colors", Icons.PALETTE),
            Map.entry("camera_effects", Icons.CAMERA),
            Map.entry("interfaces", Icons.PANELS_TOP_LEFT),
            Map.entry("debug_hud", Icons.BUG),
            Map.entry("misc", Icons.ELLIPSIS),
            Map.entry("shader_options", Icons.SUN),
            Map.entry("shader_packs", Icons.PACKAGE));

    private static boolean broken;
    private static String current = "";

    private final Screen back, theirs;
    private final VideoSettings settings;
    private String search = "";

    private VideoScreen(Screen back, Screen theirs) throws ReflectiveOperationException {
        this.back = back;
        this.theirs = theirs;
        settings = new VideoSettings();
        if (settings.pages.stream().noneMatch(page -> page.id().equals(current))) current = settings.pages.getFirst().id();
    }

    /** Ours in place of Argentum's, or the same screen if it's another one, or if an update of Argentum broke ours. */
    public static Screen inPlaceOf(Screen screen) {
        if (screen == null || broken || !Modules.GENERAL.cleanMenus.on() || !screen.getClass().getName().equals(REPLACES)) return screen;
        try {
            return new VideoScreen(Minecraft.getInstance().screen, screen);
        } catch (Exception | LinkageError e) {
            giveUp(e);
            return screen;
        }
    }

    /** From our options: ours if Argentum is there, otherwise what Minecraft has. */
    static void open(Screen back) {
        Minecraft minecraft = Minecraft.getInstance();
        Screen theirs;
        try {
            theirs = (Screen) Class.forName(REPLACES).getConstructor(Screen.class).newInstance(back);
        } catch (ReflectiveOperationException e) {
            theirs = new VideoOptionsScreen(back, minecraft.options);
        }
        minecraft.openScreen(theirs);
    }

    private static void giveUp(Throwable why) {
        broken = true;
        Gooseify.LOG.error("Our video settings don't work with this Argentum, so its own open from now on", why);
    }

    // Changes are made between frames: they can resize the window, or load the world's blocks or every texture again.

    @Override
    public void tick() {
        try {
            super.tick();
            if (minecraft.screen == this && !ui.dragging()) settings.settle();
        } catch (Exception | LinkageError e) {
            giveUp(e);
            minecraft.openScreen(theirs);
        }
    }

    @Override
    protected void close() {
        leave(() -> minecraft.openScreen(back));
    }

    private void leave(Runnable next) {
        later(settings.waiting() ? "Loading textures" : null, () -> {
            settings.finish();
            next.run();
        });
    }

    /** As Minecraft's own does, so a world played alone waits. */
    @Override
    public boolean shouldPauseGame() {
        return true;
    }

    @Override
    protected void keyPressed(char character, int key) {
        if (key == Keys.ESCAPE && !ui.typing() && !ui.popupOpen() && !search.isEmpty()) {
            search = "";
            return;
        }
        super.keyPressed(character, key);
    }

    // --- Drawing ---

    @Override
    protected void sidebar(Ui ui) {
        Canvas c = ui.c;
        c.icon(Icons.MONITOR, 33, 32, 18, Theme.accent());
        c.text(c.fit(Words.of("options.video"), SIDEBAR - 60, 15, Weight.STRONG), 52, 32, 15, Weight.STRONG, Theme.TEXT);
        float top = 60, view = H - 68 - top, y = top;
        ui.beginScroll("pages", 0, top, SIDEBAR, view);
        for (VideoSettings.Page page : settings.pages) {
            if (navigate(ui, page.title(), ICONS.getOrDefault(page.id(), Icons.SETTINGS), search.isBlank() && page.id().equals(current), y, 31)) {
                search = "";
                if (page.opens() != null) {
                    leave(page.opens());
                } else {
                    current = page.id();
                    ui.scrollToTop("video");
                }
            }
            y += 33;
        }
        ui.endScroll("pages", 0, top, SIDEBAR, view, y - top);
        if (ui.button("done", Words.of("gui.done"), 12, H - 52, SIDEBAR - 24, 36, Ui.Style.PLAIN)) close();
    }

    @Override
    protected void page(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        if (ui.startsTyping()) {
            ui.focus("video+search");
            ui.scrollToTop("video");
        }
        search = ui.field("video+search", search, "Search", Icons.SEARCH, x + w - 240, y, 240, 34, 40);
        VideoSettings.Page open = settings.pages.stream().filter(page -> page.id().equals(current)).findFirst().orElseThrow();
        c.text(search.isBlank() ? open.title() : "Search", x, y + 17, 20, Weight.STRONG, Theme.TEXT);

        String note = settings.waiting() ? "Some changes load all textures again when you leave this screen."
                : settings.needsRestart() ? "Some changes need a restart of the game." : "";
        float top = y + 48, view = h - 48 + MARGIN, at = top;
        if (!note.isEmpty()) {
            c.rect(x, top, w, 38, 8, Theme.CARD);
            c.icon(Icons.INFO, x + 20, top + 19, 15, Theme.accent());
            c.text(note, x + 38, top + 19, 13, Theme.TEXT);
            top += 50;
            view -= 50;
            at = top;
        }
        ui.beginScroll("video", x, top, w + 14, view);
        if (search.isBlank()) {
            for (List<VideoSettings.Row> group : open.groups()) at += card(ui, group, x, at, w) + 14;
        } else {
            for (VideoSettings.Page page : settings.pages) {
                List<VideoSettings.Row> found = new ArrayList<>();
                for (List<VideoSettings.Row> group : page.groups()) {
                    for (VideoSettings.Row row : group) if (row.matches(search.strip())) found.add(row);
                }
                if (found.isEmpty()) continue;
                c.text(page.title(), x + 2, at + 8, 13, Weight.STRONG, Theme.SOFT);
                at += 24 + card(ui, found, x, at + 24, w) + 20;
            }
            if (at == top) c.centred("No setting matches \u201c" + search.strip() + "\u201d", x + w / 2, top + view / 2 - 40, 14, Weight.MEDIUM, Theme.MUTED);
        }
        ui.endScroll("video", x, top, w + 14, view, at - top + 8);
    }

    /** Returns the height used. */
    private float card(Ui ui, List<VideoSettings.Row> rows, float x, float y, float w) {
        return Card.draw(ui, rows.stream().map(row -> row(ui, row)).toList(), x, y, w);
    }

    private Card.Row row(Ui ui, VideoSettings.Row row) {
        String id = "video+" + row.id;
        int at = row.at(), last = row.count() - 1;
        Card.Row shown = switch (row.kind) {
            case TOGGLE -> Card.toggle(ui, id, row.name, row.about, at == 1, on -> settings.set(row, on ? 1 : 0));
            case CHOICE -> Card.choice(ui, id, row.name, row.about, row.labels, at, i -> settings.set(row, i));
            case SLIDER -> Card.slider(ui, id, row.name, row.about, (float) at / last, last, row.valueText(), to -> settings.set(row, Math.round(to * last)));
        };
        return shown.tip(row.tip).when(row.available());
    }

    /** For the harness. */
    public VideoSettings settings() {
        return settings;
    }

    /** For the harness: the page with this title. */
    public void show(String title) {
        for (VideoSettings.Page page : settings.pages) if (page.title().equalsIgnoreCase(title)) current = page.id();
    }
}
