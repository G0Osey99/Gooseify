package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.util.Keys;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Every option of the game and of the mods around it, in one window with one search. It opens in place of Minecraft's
 * options screen, of every screen behind that, of Argentum's video settings and of Cera's shader packs.
 */
public final class OptionsWindow extends WindowScreen {
    /** In the sidebar's order. */
    public enum Tab { GAME, CONTROLS, VIDEO, SHADERS, PACKS, SOUNDS, CHAT, SKIN, LANGUAGE }

    private static final String SEARCH = "options+search";

    /** The page that was open last, and how far down each of them is. Until the game closes. */
    private static Tab last = Tab.GAME;
    private static final Map<String, Ui.Scroll> PLACES = new HashMap<>();

    private final Screen back;
    /** Without video settings if they're only on a screen of their own, and without shaders if there are none. */
    private final Map<Tab, OptionPage> pages = new EnumMap<>(Tab.class);
    private final VideoPage video;
    private Tab current;
    private String search = "";

    /** At the page that was open last if {@code first} is null. */
    OptionsWindow(Screen back, Tab first) {
        this(back, first, "");
    }

    OptionsWindow(Screen back, Tab first, String search) {
        this.back = back;
        this.search = search;
        video = VideoPage.create(back);
        pages.put(Tab.GAME, new GamePage(this, video));
        pages.put(Tab.CONTROLS, new ControlsPage());
        if (video != null) pages.put(Tab.VIDEO, video);
        if (video != null && video.hasShaders()) pages.put(Tab.SHADERS, new ShadersPage(this, video));
        pages.put(Tab.PACKS, new PacksPage(this));
        pages.put(Tab.SOUNDS, new SoundsPage());
        pages.put(Tab.CHAT, new ChatOptionsPage(this));
        pages.put(Tab.SKIN, new SkinPage());
        pages.put(Tab.LANGUAGE, new LanguagePage(this));
        ui.keepScrolls(PLACES);
        ui.scrollToTop(SEARCH);
        show(first != null ? first : last);
    }

    private void show(Tab tab) {
        current = last = has(tab) ? tab : Tab.GAME;
    }

    boolean has(Tab tab) {
        return pages.containsKey(tab);
    }

    @Override
    public void tick() {
        super.tick();
        for (OptionPage page : pages.values()) if (minecraft.screen == this) page.tick(ui);
    }

    /** As Minecraft's own do, so a world played alone waits. */
    @Override
    public boolean shouldPauseGame() {
        return true;
    }

    @Override
    protected void close() {
        leave(() -> minecraft.openScreen(back));
    }

    /** First does what the pages left for later. All of them, because the search changes things on any. */
    void leave(Runnable next) {
        later(pages.values().stream().map(OptionPage::leaving).filter(Objects::nonNull).findFirst().orElse(null), () -> {
            for (OptionPage page : pages.values()) page.leave();
            next.run();
        });
    }

    private void go(Tab tab, Runnable then) {
        leave(() -> {
            search = "";
            show(tab);
            then.run();
        });
    }

    @Override
    public void removed() {
        super.removed();
        // Something else can open over it, when the server closes the connection for one.
        minecraft.options.save();
        if (pages.get(Tab.SHADERS) instanceof ShadersPage shaders) shaders.leave();
    }

    @Override
    protected void sidebar(Ui ui) {
        Canvas c = ui.c;
        c.icon(Icons.SETTINGS, 33, 32, 18, Theme.accent());
        c.text(c.fit(Words.of("options.title"), SIDEBAR - 64, 15, Weight.STRONG), 52, 32, 15, Weight.STRONG, Theme.TEXT);
        if (ui.startsTyping() && !(search.isBlank() && pages.get(current).searches())) {
            ui.focus(SEARCH);
            ui.scrollToTop(SEARCH);
        }
        search = ui.field(SEARCH, search, "Search options", Icons.SEARCH, 12, 56, SIDEBAR - 24, 34, 40);
        float y = 102;
        for (Tab tab : Tab.values()) {
            OptionPage page = pages.get(tab);
            if (page == null && tab != Tab.VIDEO) continue;
            String title = page == null ? Words.of("options.videoTitle") : page.title();
            if (navigate(ui, title, page == null ? Icons.MONITOR : page.icon(), search.isBlank() && tab == current, y, 34, wordSize())) {
                if (page == null) leave(() -> VideoPage.openTheirs(this));
                else go(tab, () -> {
                });
            }
            y += 37;
        }
        if (ui.button("mods", "Mods and HUDs", Icons.LAYOUT_GRID, 12, H - 94, SIDEBAR - 24, 36, Ui.Style.PLAIN, true)) leave(() -> Menu.openMods(back));
        if (ui.button("done", Words.of("gui.done"), 12, H - 52, SIDEBAR - 24, 36, Ui.Style.PLAIN)) close();
    }

    @Override
    protected void page(Ui ui, float x, float y, float w, float h) {
        if (search.isBlank()) pages.get(current).draw(ui, x, y, w, h);
        else results(ui, x, y, w, h);
    }

    // --- Search ---

    /** Everything that fits, ready to be changed right here, under a title that leads to its page. */
    private void results(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        String wanted = search.strip();
        c.text(c.fit("Results for \u201c" + wanted + "\u201d", w, 20, Weight.STRONG), x, y + 17, 20, Weight.STRONG, Theme.TEXT);
        float top = y + 48, view = h - 48 + MARGIN, at = top;
        ui.beginScroll(SEARCH, x, top, w + 14, view);

        List<Card.Row> named = new ArrayList<>(), mods = new ArrayList<>();
        for (Module module : Modules.all()) {
            if (module.matches(wanted)) mods.add(Card.link(ui, "mod+" + module.id, module.name, module.about, () -> leave(() -> Menu.openAt(module, this))));
        }
        pages.forEach((tab, page) -> {
            if (Card.matching(wanted, page.title())) named.add(Card.link(ui, "go+" + tab, page.title(), "", () -> go(tab, () -> {
            })));
            else for (OptionPage.Found each : page.find(ui, wanted, false)) {
                if (Card.matching(wanted, each.title())) named.add(Card.link(ui, "go+" + each.title(), each.title(), "", () -> go(tab, each.open())));
            }
        });
        Map<OptionPage.Found, Tab> found = find(ui, wanted, false);
        if (found.isEmpty() && named.isEmpty() && mods.isEmpty()) found = find(ui, wanted, true);

        if (!named.isEmpty()) at += Card.groups(ui, List.of(new Card.Group("Pages", false, named)), x, at, w);
        for (var each : found.entrySet()) {
            at += link(ui, each.getKey().title(), x, at, () -> go(each.getValue(), each.getKey().open()));
            at += Card.draw(ui, each.getKey().rows(), x, at, w) + 20;
        }
        if (!mods.isEmpty()) at += Card.groups(ui, List.of(new Card.Group("Mods", false, mods)), x, at, w);
        if (at == top) c.centred("No option matches \u201c" + wanted + "\u201d", x + w / 2, top + view / 2 - 40, 14, Weight.MEDIUM, Theme.MUTED);
        ui.endScroll(SEARCH, x, top, w + 14, view, at - top);
    }

    private Map<OptionPage.Found, Tab> find(Ui ui, String wanted, boolean deep) {
        Map<OptionPage.Found, Tab> found = new LinkedHashMap<>();
        pages.forEach((tab, page) -> {
            for (OptionPage.Found each : page.find(ui, wanted, deep)) if (!each.rows().isEmpty()) found.put(each, tab);
        });
        return found;
    }

    /** A heading that opens the page it names. Returns the height used. */
    private static float link(Ui ui, String title, float x, float y, Runnable open) {
        Canvas c = ui.c;
        float textW = c.width(title, 13, Weight.STRONG), over = ui.ease("open+" + title, ui.hit(x, y - 4, textW + 24, 24));
        int ink = Theme.mix(Theme.SOFT, Theme.TEXT, over);
        c.text(title, x + 2, y + 8, 13, Weight.STRONG, ink);
        c.icon(Icons.CHEVRON_RIGHT, x + textW + 12, y + 8, 14, ink);
        if (ui.clicked(x, y - 4, textW + 24, 24)) open.run();
        return 24;
    }

    @Override
    protected void keyPressed(char character, int key) {
        if (key == Keys.ESCAPE && !asking() && !ui.typing() && !ui.popupOpen()) {
            if (!search.isEmpty()) {
                search = "";
                return;
            }
            if (pages.get(current).back()) return;
        }
        super.keyPressed(character, key);
    }

    // --- For the harness ---

    /** Null if they're only on a screen of their own. */
    public VideoSettings videoSettings() {
        return video == null ? null : video.settings();
    }

    /** Opens this part of the video settings. */
    public void showVideo(String title) {
        search = "";
        show(Tab.VIDEO);
        video.show(title);
    }
}
