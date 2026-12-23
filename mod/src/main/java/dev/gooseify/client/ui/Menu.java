package dev.gooseify.client.ui;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.util.Keys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;

import java.util.List;

/** The client's one window: a sidebar of pages and the page itself. */
public final class Menu extends GooseScreen {
    public static final float W = 920, H = 590, SIDEBAR = 180, MARGIN = 24;

    private static final ModsPage MODS = new ModsPage();
    private static final List<Page> PAGES = new java.util.ArrayList<>(List.of(MODS, new ProfilesPage(), new SettingsPage()));
    private static Page current = MODS;

    private final Screen back;

    public Menu(Screen back) {
        this.back = back;
    }

    /** Adds a page after Mods. */
    public static void addPage(Page page) {
        PAGES.add(PAGES.size() - 2, page);
    }

    public static void open() {
        Minecraft.getInstance().openScreen(new Menu(null));
    }

    public static void open(Page page) {
        current = page;
        open();
    }

    /** Opens at the grid of mods, wherever it was last. For buttons that say so; its key goes back to where it was. */
    public static void openMods(Screen back) {
        current = MODS;
        MODS.home();
        Minecraft.getInstance().openScreen(new Menu(back));
    }

    /** Opens straight at one module's settings. */
    public static void openAt(Module module, Screen back) {
        current = MODS;
        MODS.show(module);
        Minecraft.getInstance().openScreen(new Menu(back));
    }

    /** For the harness: the page with this title. */
    public static void select(String title) {
        for (Page page : PAGES) if (page.title().equalsIgnoreCase(title)) current = page;
    }

    @Override
    protected float scale() {
        float s = Modules.GENERAL.menuScale();
        // Never larger than the window it's in.
        return Math.min(s, Math.min(minecraft.width / (W + 24), minecraft.height / (H + 24)));
    }

    @Override
    protected void draw(Ui ui, float width, float height) {
        Canvas c = ui.c;
        float t = Modules.GENERAL.reduceMotion.on() ? 1 : Ui.easeOut(age() / 0.16f);
        if (minecraft.world == null) HomeScreen.backdrop(c, width, height);
        c.rect(0, 0, width, height, Theme.alpha(Theme.SCRIM, t));
        float grow = 0.985f + 0.015f * t;
        c.push((width - W * grow) / 2, (height - H * grow) / 2, grow, t);
        c.rect(-1, -1, W + 2, H + 2, 13, Theme.HAIRLINE_STRONG);
        c.rect(0, 0, W, H, 12, Theme.WINDOW);
        sidebar(ui);
        current.draw(ui, SIDEBAR + MARGIN, MARGIN, W - SIDEBAR - MARGIN * 2, H - MARGIN * 2);
        c.pop();
    }

    private void sidebar(Ui ui) {
        Canvas c = ui.c;
        c.rect(0, 0, SIDEBAR + 12, H, 12, Theme.SIDEBAR);
        c.rect(SIDEBAR, 0, 12, H, Theme.WINDOW);
        c.rect(SIDEBAR, 0, 1 / c.scale(), H, Theme.HAIRLINE);
        Brand.mark(c, 20, 19, 26);
        c.text("Gooseify", 54, 32, 16, Weight.STRONG, Theme.TEXT);
        float y = 66;
        for (Page page : PAGES) {
            boolean mine = page == current;
            float on = ui.ease("nav+" + page.title(), mine), over = ui.ease("nav~" + page.title(), ui.hit(12, y, SIDEBAR - 24, 36));
            c.rect(12, y, SIDEBAR - 24, 36, 8, Theme.mix(Theme.alpha(Theme.RAISED, over * 0.6f), Theme.RAISED, on));
            c.icon(page.icon(), 30, y + 18, 16, Theme.mix(Theme.MUTED, Theme.accent(), on));
            c.text(page.title(), 48, y + 18, 14, Theme.mix(Theme.mix(Theme.SOFT, Theme.TEXT, over), Theme.TEXT, on));
            if (ui.clicked(12, y, SIDEBAR - 24, 36)) {
                if (mine && page == MODS) MODS.show(null);
                current = page;
            }
            y += 40;
        }
        boolean inWorld = minecraft.world != null;
        if (ui.button("edit-hud", "Move HUDs", Icons.MOVE, 12, H - 80, SIDEBAR - 24, 36, Ui.Style.PLAIN, inWorld)) {
            minecraft.openScreen(new HudEditor(this));
        }
        if (!inWorld && ui.hit(12, H - 80, SIDEBAR - 24, 36)) ui.tip("edit-hud?", "Join a world first");
        c.text("Version " + Gooseify.version(), 20, H - 24, 12, Theme.MUTED);
    }

    @Override
    protected void keyPressed(char character, int key) {
        if (key == Keys.ESCAPE && !ui.typing() && !ui.popupOpen() && current == MODS && MODS.back()) return;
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
