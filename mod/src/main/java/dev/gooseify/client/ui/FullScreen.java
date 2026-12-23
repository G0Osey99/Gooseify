package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.Hud;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.util.Keys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.menu.TitleScreen;

/** A screen that fills the window, in the look of the home screen it's opened from. */
abstract class FullScreen extends GooseScreen {
    static final float LEFT = 96;
    private static final float HEADER = 104;

    /** The row in the list that's chosen, or -1. */
    protected int chosen = -1;
    private int clicked = -1;
    private long clickedAt;

    protected abstract String title();

    /** Fills this rectangle, under the title. */
    protected abstract void content(Ui ui, float x, float y, float w, float h);

    /** Buttons beside the title. They end at {@code right} and are centred on {@code mid}. */
    protected void actions(Ui ui, float right, float mid) {
    }

    @Override
    protected float scale() {
        return homeScale();
    }

    static float homeScale() {
        return Math.min(Hud.baseScale() * Modules.GENERAL.menuSize.asFloat() / 100, Minecraft.getInstance().height / 520f);
    }

    @Override
    protected void draw(Ui ui, float width, float height) {
        Canvas c = ui.c;
        HomeScreen.backdrop(c, width, height);
        float x = width < 1000 ? 48 : LEFT, w = Math.min(860, width - x * 2);
        // The arrow hangs in the margin, so the title starts where the list does.
        if (ui.iconButton("back", Icons.ARROW_LEFT, Words.of("gui.back"), x - 42, 47, 34, Theme.SOFT)) close();
        c.text(title(), x, 64, 24, Weight.STRONG, Theme.TEXT);
        actions(ui, x + w, 64);
        content(ui, x, HEADER, w, height - HEADER);
    }

    /** The background of a row in a list, which a press chooses unless it's on one of its buttons. True when it's pressed twice. */
    protected final boolean row(Ui ui, int index, float x, float y, float w, float h, boolean onButton) {
        Canvas c = ui.c;
        boolean mine = index == chosen;
        float over = ui.ease("row+" + index, ui.hit(x, y, w, h)), on = ui.ease("row~" + index, mine);
        c.rect(x, y, w, h, 10, Theme.mix(Theme.CARD, Theme.RAISED, Math.max(over * 0.7f, on)));
        c.border(x, y, w, h, 10, 1, Theme.mix(Theme.HAIRLINE, Theme.accent(), on));
        if (onButton || !ui.clicked(x, y, w, h)) return false;
        long now = System.currentTimeMillis();
        boolean twice = clicked == index && now - clickedAt < 300;
        clicked = twice ? -1 : index;
        clickedAt = now;
        chosen = index;
        return twice;
    }

    /** Up and down choose another row. True when Enter is pressed on one. */
    protected final boolean keys(Ui ui, String scroll, int rows, float rowH) {
        int step = (ui.keyTyped(Keys.DOWN) ? 1 : 0) - (ui.keyTyped(Keys.UP) ? 1 : 0);
        if (step != 0 && rows > 0) {
            chosen = Math.clamp(chosen + step, 0, rows - 1);
            ui.scrollTo(scroll, chosen * rowH, rowH);
        }
        chosen = Math.min(chosen, rows - 1);
        return chosen >= 0 && (ui.keyTyped(Keys.RETURN) || ui.keyTyped(Keys.NUMPADENTER));
    }

    /** What's shown instead of an empty list. */
    protected static void nothing(Ui ui, char icon, String title, String about, float x, float y, float w) {
        Canvas c = ui.c;
        c.rect(x, y, w, 148, 10, Theme.CARD);
        c.border(x, y, w, 148, 10, 1, Theme.HAIRLINE);
        c.icon(icon, x + w / 2, y + 44, 26, Theme.MUTED);
        c.centred(title, x + w / 2, y + 84, 15, Weight.STRONG, Theme.TEXT);
        c.centred(about, x + w / 2, y + 108, 13, Weight.MEDIUM, Theme.SOFT);
    }

    @Override
    protected void close() {
        minecraft.openScreen(new TitleScreen());
    }
}
