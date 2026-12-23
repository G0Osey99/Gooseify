package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.Modules;
import net.minecraft.client.Minecraft;

/** A window in the middle of the screen: a sidebar, and a page beside it. */
abstract class WindowScreen extends GooseScreen {
    public static final float W = 920, H = 590, SIDEBAR = 180, MARGIN = 24;

    /** From one of our windows to another only what's in it changes. */
    private final boolean follows = Minecraft.getInstance().screen instanceof WindowScreen;

    /** Fills the sidebar, from 0, 0. */
    protected abstract void sidebar(Ui ui);

    /** Fills this rectangle, which has its margins already taken off. */
    protected abstract void page(Ui ui, float x, float y, float w, float h);

    @Override
    protected float scale() {
        return fitting(W, H);
    }

    /** The menu's size, but never so large that something this big isn't all there. */
    static float fitting(float w, float h) {
        Minecraft minecraft = Minecraft.getInstance();
        return Math.min(Modules.GENERAL.menuScale(), Math.min(minecraft.width / (w + 24), minecraft.height / (h + 24)));
    }

    @Override
    protected void draw(Ui ui, float width, float height) {
        Canvas c = ui.c;
        float t = follows || Modules.GENERAL.reduceMotion.on() ? 1 : Ui.easeOut(age() / 0.16f);
        if (minecraft.world == null) HomeScreen.backdrop(c, width, height);
        c.rect(0, 0, width, height, Theme.alpha(Theme.SCRIM, t));
        float grow = 0.985f + 0.015f * t;
        c.push((width - W * grow) / 2, (height - H * grow) / 2, grow, t);
        c.rect(-1, -1, W + 2, H + 2, 13, Theme.HAIRLINE_STRONG);
        c.rect(0, 0, W, H, 12, Theme.WINDOW);
        c.rect(0, 0, SIDEBAR + 12, H, 12, Theme.SIDEBAR);
        c.rect(SIDEBAR, 0, 12, H, Theme.WINDOW);
        c.rect(SIDEBAR, 0, 1 / c.scale(), H, Theme.HAIRLINE);
        sidebar(ui);
        page(ui, SIDEBAR + MARGIN, MARGIN, W - SIDEBAR - MARGIN * 2, H - MARGIN * 2);
        c.pop();
    }

    /** One page in the sidebar. True when it's clicked. */
    protected static boolean navigate(Ui ui, String title, char icon, boolean selected, float y, float h) {
        return navigate(ui, title, icon, selected, y, h, 14);
    }

    /** For titles in Minecraft's words. Most languages need more room than English, and one size for every line looks best. */
    protected static float wordSize() {
        return Words.english() ? 14 : 12;
    }

    protected static boolean navigate(Ui ui, String title, char icon, boolean selected, float y, float h, float size) {
        Canvas c = ui.c;
        float x = 12, w = SIDEBAR - 24;
        float on = ui.ease("nav+" + title, selected), over = ui.ease("nav~" + title, ui.hit(x, y, w, h));
        c.rect(x, y, w, h, 8, Theme.mix(Theme.alpha(Theme.RAISED, over * 0.6f), Theme.RAISED, on));
        c.icon(icon, 30, y + h / 2, 16, Theme.mix(Theme.MUTED, Theme.accent(), on));
        c.text(c.fit(title, SIDEBAR - 12 - 6 - 48, size, Weight.MEDIUM), 48, y + h / 2, size, Theme.mix(Theme.mix(Theme.SOFT, Theme.TEXT, over), Theme.TEXT, on));
        return ui.clicked(x, y, w, h);
    }
}
