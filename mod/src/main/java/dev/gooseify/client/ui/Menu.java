package dev.gooseify.client.ui;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.config.Config;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.setting.Key;
import dev.gooseify.client.util.Keys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The client's one window: a sidebar of pages and the page itself. */
public final class Menu extends WindowScreen {
    private static final ModsPage MODS = new ModsPage();
    static final ReplaysPage REPLAYS = new ReplaysPage();
    private static final List<Page> PAGES = new java.util.ArrayList<>(List.of(MODS, new WaypointsPage(), new ProfilesPage(), REPLAYS, new SettingsPage()));
    private static Page current = MODS;

    /** How far down each page is, for the next time it opens. */
    private static final Map<String, Ui.Scroll> PLACES = new HashMap<>();

    private static final int SETTLED = 60;
    /** How long the player has been looking at a world in this game, up to when the hint shows. */
    private static int looking;

    private final Screen back;
    /** The mod another screen sent you to. Escape goes straight back there, not to the other mods. */
    private Module only;

    public Menu(Screen back) {
        this.back = back;
        ui.keepScrolls(PLACES);
        REPLAYS.again();
    }

    /** Adds a page after Mods. */
    public static void addPage(Page page) {
        PAGES.add(PAGES.size() - 4, page);
    }

    public static void open() {
        Minecraft.getInstance().openScreen(new Menu(null));
    }

    public static void open(Page page) {
        current = page;
        open();
    }

    /** Nothing in a world says how to get here. So a new player's first few games do, until they use the key. */
    public static void hint() {
        Minecraft minecraft = Minecraft.getInstance();
        int key = Modules.GENERAL.menuKey.get(), left = Config.menuHints();
        if (left == 0 || looking >= SETTLED || key == Key.NONE || minecraft.world == null || minecraft.player == null || minecraft.screen != null) return;
        if (++looking < SETTLED) return;
        Config.menuHints(left - 1);
        Notices.show(Icons.LAYOUT_GRID, Theme.accent(), Key.label(key) + " opens the menu", "Every mod, HUD and setting is in there", 10_000);
    }

    /** Opens at the grid of mods, wherever it was last. For buttons that say so; its key goes back to where it was. */
    public static void openMods(Screen back) {
        current = MODS;
        MODS.home();
        PLACES.clear();
        Minecraft.getInstance().openScreen(new Menu(back));
    }

    /** Opens straight at one module's settings. */
    public static void openAt(Module module, Screen back) {
        current = MODS;
        MODS.show(module);
        PLACES.remove("detail");
        Menu menu = new Menu(back);
        menu.only = back == null ? null : module;
        Minecraft.getInstance().openScreen(menu);
    }

    /** The game's options in place of this menu. */
    static void openOptions(OptionsWindow.Tab tab, String search) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.openScreen(new OptionsWindow(minecraft.screen instanceof Menu menu ? menu.back : minecraft.screen, tab, search));
    }

    /** For the harness: the page with this title. */
    public static void select(String title) {
        for (Page page : PAGES) if (page.title().equalsIgnoreCase(title)) current = page;
    }

    @Override
    protected void page(Ui ui, float x, float y, float w, float h) {
        current.draw(ui, x, y, w, h);
    }

    @Override
    protected void sidebar(Ui ui) {
        Canvas c = ui.c;
        Brand.mark(c, 20, 19, 26);
        c.text("Gooseify", 54, 32, 16, Weight.STRONG, Theme.TEXT);
        float y = 66;
        if (!current.shown()) current = MODS;
        for (Page page : PAGES) {
            if (!page.shown()) continue;
            boolean mine = page == current;
            if (navigate(ui, page.title(), page.icon(), mine, y, 36)) {
                if (mine && page == MODS) MODS.show(null);
                current = page;
            }
            y += 40;
        }
        if (ui.button("options", "Game options", Icons.GAMEPAD_2, 12, H - 122, SIDEBAR - 24, 36, Ui.Style.PLAIN, true)) openOptions(null, "");
        boolean inWorld = minecraft.world != null;
        if (ui.button("edit-hud", "Move HUDs", Icons.MOVE, 12, H - 80, SIDEBAR - 24, 36, Ui.Style.PLAIN, inWorld)) {
            minecraft.openScreen(new HudEditor(this));
        }
        if (!inWorld && ui.hit(12, H - 80, SIDEBAR - 24, 36)) ui.tip("edit-hud?", "Join a world first");
        c.text("Version " + Gooseify.version(), 20, H - 24, 12, Theme.MUTED);
    }

    @Override
    protected void keyPressed(char character, int key) {
        boolean done = only != null && MODS.shows(only);
        if (key == Keys.ESCAPE && !asking() && !ui.typing() && !ui.popupOpen() && current == MODS && !done && MODS.back()) return;
        if (Modules.GENERAL.menuKey.matches(key) && !ui.typing()) {
            close();
            return;
        }
        super.keyPressed(character, key);
    }

    @Override
    protected void close() {
        minecraft.openScreen(back);
    }
}
