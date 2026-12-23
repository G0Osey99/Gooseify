package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.Window;

/** Draws the buttons and sliders of Minecraft's own screens in our style. Coordinates are Minecraft's. */
public final class CleanMenus {
    private CleanMenus() {
    }

    public static boolean on() {
        return Modules.GENERAL.cleanMenus.on() && !Canvas.get().isDrawing();
    }

    private static void within(Runnable draw) {
        Canvas c = Canvas.get();
        int scale = new Window(Minecraft.getInstance()).getScale();
        c.begin();
        c.push(0, 0, scale, 1);
        draw.run();
        c.pop();
        c.end();
    }

    /** The home screen's background, for a screen that would have dirt. */
    public static void backdrop() {
        waiting("", "", -1);
    }

    /** What the game is busy with, on the home screen's background. Below 0 there's no telling how far it is. */
    public static void waiting(String title, String about, int percent) {
        Canvas c = Canvas.get();
        float scale = FullScreen.homeScale();
        c.begin();
        c.push(0, 0, scale, 1);
        float w = c.width() / scale, h = c.height() / scale, mid = w / 2, y = h / 2 - 40;
        HomeScreen.backdrop(c, w, h);
        String said = Words.label(title, Words.english());
        c.centred(c.fit(said, w - 80, 20, Weight.STRONG), mid, y, 20, Weight.STRONG, Theme.TEXT);
        if (!about.equals(title)) c.centred(c.fit(Words.plain(about), w - 80, 14, Weight.MEDIUM), mid, y + 28, 14, Weight.MEDIUM, Theme.SOFT);
        if (percent >= 0) {
            c.rect(mid - 130, y + 54, 260, 6, 3, Theme.RAISED);
            c.rect(mid - 130, y + 54, Math.clamp(percent * 2.6f, 6, 260), 6, 3, Theme.accent());
        }
        c.pop();
        c.end();
    }

    public static void box(int x, int y, int w, int h, boolean active, boolean hovered) {
        Canvas c = Canvas.get();
        within(() -> {
            c.rect(x, y, w, h, 3.5f, !active ? 0xFF1B1B1D : hovered ? 0xFF323236 : Theme.RAISED);
            c.border(x, y, w, h, 3.5f, 0.5f, Theme.HAIRLINE);
        });
    }

    public static void label(String text, int x, int y, int w, int h, boolean active, boolean hovered) {
        Canvas c = Canvas.get();
        within(() -> c.centred(c.fit(text, w - 6, 7, Weight.MEDIUM), x + w / 2f, y + h / 2f, 7, Weight.MEDIUM,
                !active ? Theme.DISABLED : hovered ? Theme.BRIGHT : Theme.TEXT));
    }

    /** How far a slider is, as a filled part of its button. */
    public static void slider(int x, int y, int h, int knobX) {
        Canvas c = Canvas.get();
        within(() -> {
            c.rect(x, y, knobX + 8 - x, h, 3.5f, Theme.alpha(Theme.accent(), 0.24f));
            // Along the bottom edge, so it never crosses the label.
            c.rect(x + 3, y + h - 1.5f, Math.max(0, knobX + 2 - x), 1, 0.5f, Theme.accent());
        });
    }
}
