package dev.gooseify.client.ui;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.menu.options.VideoOptionsScreen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/** Minecraft's Video Settings with everything the speed mods add, a part at a time. In place of Argentum's own screen. */
final class VideoPage extends OptionPage {
    static final String SHADERS = "shader_packs";
    private static final String REPLACES = "dev.rdh.argentum.impl.gui.VideoOptionsScreen", REPLACES_PACKS = "dev.rdh.cera.modules.shaders.ShaderPacksScreen";
    private static final float CHIP = 30;

    private static boolean broken;
    /** The part that was open last. */
    private static String part = "";

    private final Screen back;
    private VideoSettings settings;
    private List<VideoSettings.Page> parts;
    /** They keep the words of the one they were read in. */
    private String language;

    private VideoPage(Screen back) throws ReflectiveOperationException {
        super("Video settings", "options.videoTitle", Icons.MONITOR);
        this.back = back;
        read();
    }

    private void read() throws ReflectiveOperationException {
        language = options.language;
        settings = new VideoSettings();
        // Shaders have a page to themselves.
        parts = settings.pages.stream().filter(page -> !page.id().equals(SHADERS)).toList();
        if (parts.stream().noneMatch(page -> page.id().equals(part))) part = parts.getFirst().id();
    }

    /** Null without Argentum, or if an update of it broke ours. */
    static VideoPage create(Screen back) {
        if (broken) return null;
        try {
            Class.forName(REPLACES, false, VideoPage.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            return null;
        }
        try {
            return new VideoPage(back);
        } catch (Exception | LinkageError e) {
            giveUp(e);
            return null;
        }
    }

    /** Ours in place of theirs, or the same screen if it's another one, or if ours doesn't work. */
    static Screen inPlaceOf(Screen screen) {
        String kind = screen.getClass().getName();
        OptionsWindow.Tab tab = kind.equals(REPLACES) ? OptionsWindow.Tab.VIDEO : kind.equals(REPLACES_PACKS) ? OptionsWindow.Tab.SHADERS : null;
        if (tab == null || broken || tab == OptionsWindow.Tab.SHADERS && ShadersPage.broken()) return screen;
        OptionsWindow ours = new OptionsWindow(Minecraft.getInstance().screen, tab);
        return ours.has(tab) ? ours : screen;
    }

    /** Argentum's own if it's there, otherwise Minecraft's. */
    static void openTheirs(Screen back) {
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
    void tick(Ui ui) {
        super.tick(ui);
        if (!ui.dragging()) careful(() -> {
            settings.settle();
            if (!language.equals(options.language)) read();
        });
    }

    @Override
    String leaving() {
        return !broken && settings.waiting() ? "Loading textures" : null;
    }

    @Override
    void leave() {
        super.leave();
        careful(() -> settings.finish());
    }

    private interface Change {
        void run() throws ReflectiveOperationException;
    }

    private void careful(Change change) {
        if (broken) return;
        try {
            change.run();
        } catch (Exception | LinkageError e) {
            giveUp(e);
            openTheirs(back);
        }
    }

    VideoSettings settings() {
        return settings;
    }

    // --- Rows ---

    boolean hasShaders() {
        return settings.pages.size() > parts.size();
    }

    /** What the shaders' page has from here. */
    VideoSettings.Page shaders() {
        return settings.pages.stream().filter(page -> page.id().equals(SHADERS)).findFirst().orElseThrow();
    }

    /** The settings with these ids, for a page that has some of them too. */
    List<Card.Row> rows(Ui ui, String... ids) {
        List<Card.Row> rows = new ArrayList<>();
        for (String id : ids) {
            VideoSettings.Row row = settings.find(id);
            if (row != null) rows.add(row(ui, row, to -> settings.set(row, to)));
        }
        return rows;
    }

    static Card.Row row(Ui ui, VideoSettings.Row row, IntConsumer set) {
        String id = "video+" + row.id;
        int at = row.at(), last = row.count() - 1;
        Card.Row shown = switch (row.kind) {
            case TOGGLE -> Card.toggle(ui, id, row.name, row.about, at == 1, on -> set.accept(on ? 1 : 0));
            case CHOICE -> Card.choice(ui, id, row.name, row.about, row.labels, at, set::accept);
            case SLIDER -> Card.slider(ui, id, row.name, row.about, (float) at / last, last / row.together, row.valueText(), at, row.count(), row::number, set, to -> set.accept(Math.round(to * last)));
        };
        return shown.tip(row.tip).words(row.words).when(row.available()).reset(row.start() >= 0 && row.start() != at, () -> set.accept(row.start()));
    }

    private List<Card.Group> groups(Ui ui, VideoSettings.Page page) {
        return page.groups().stream()
                .map(group -> new Card.Group(group.title(), group.pairs(), group.rows().stream().map(row -> row(ui, row, to -> settings.set(row, to))).toList()))
                .toList();
    }

    @Override
    protected List<Card.Group> groups(Ui ui) {
        return groups(ui, open());
    }

    @Override
    List<Found> find(Ui ui, String search, boolean deep) {
        return parts.stream().map(page -> new Found(title() + ": " + page.title(), matching(groups(ui, page), search, deep), () -> part = page.id())).toList();
    }

    // --- Drawing ---

    private VideoSettings.Page open() {
        return parts.stream().filter(page -> page.id().equals(part)).findFirst().orElse(parts.getFirst());
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        c.text(title(), x, y + 17, 20, Weight.STRONG, Theme.TEXT);
        List<Card.Group> groups = groups(ui);
        reset(ui, groups, x + w, y);
        // They share what's left of the line, so none has to go on another one just because of a few pixels.
        float cx = x, cy = y + 48, over = -4 - w;
        for (VideoSettings.Page page : parts) over += ui.chipWidth(page.title()) + 4;
        float less = Math.clamp(over / parts.size(), 0, 10);
        for (VideoSettings.Page page : parts) {
            float chipW = ui.chipWidth(page.title()) - less;
            if (cx > x && cx + chipW > x + w + 0.5f) {
                cx = x;
                cy += CHIP + 4;
            }
            if (ui.chip("video+" + page.id(), page.title(), page.id().equals(part), cx, cy, chipW, CHIP)) part = page.id();
            cx += chipW + 4;
        }
        VideoSettings.Page open = open();
        String note = settings.waiting() ? "Some changes load all textures again when you leave this page"
                : settings.needsRestart() ? "Some changes need a restart of the game" : "";
        float top = cy + CHIP + 14;
        if (!note.isEmpty()) {
            c.rect(x, top, w, 38, 8, Theme.CARD);
            c.icon(Icons.INFO, x + 20, top + 19, 15, Theme.accent());
            c.text(note, x + 38, top + 19, 13, Theme.TEXT);
            top += 52;
        }
        String id = "video+" + part;
        float view = y + h + WindowScreen.MARGIN - top, at = top;
        ui.beginScroll(id, x, top, w + 14, view);
        if (!open.note().isEmpty()) {
            c.text(open.note(), x + 2, at + 8, 13, Theme.SOFT);
            at += 32;
        }
        if (open.opens() != null) at += Card.draw(ui, List.of(Card.button(ui, "opens", open.title(), "", "Open", open.opens())), x, at, w) + 20;
        at += Card.groups(ui, groups, x, at, w);
        ui.endScroll(id, x, top, w + 14, view, at - top);
    }

    void show(String title) {
        for (VideoSettings.Page page : parts) if (page.title().equalsIgnoreCase(title)) part = page.id();
    }
}
