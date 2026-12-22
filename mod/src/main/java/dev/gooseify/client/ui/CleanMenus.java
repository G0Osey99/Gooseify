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
