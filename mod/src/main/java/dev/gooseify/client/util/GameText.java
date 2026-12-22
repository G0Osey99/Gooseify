package dev.gooseify.client.util;

import dev.gooseify.client.gfx.Canvas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.platform.GlStateManager;

import java.util.function.Consumer;

/** Minecraft's own font on the canvas, for text from the server: that uses symbols ours doesn't have. */
public final class GameText {
    private GameText() {
    }

    /** Draws with the origin at x, y (in the canvas's units) and one font pixel {@code pixel} units big. */
    public static void draw(Canvas c, float x, float y, float pixel, Consumer<TextRenderer> lines) {
        float left = Math.round((x - c.localX(0)) * c.scale()), top = Math.round((y - c.localY(0)) * c.scale());
        float size = pixel * c.scale();
        c.raw(() -> {
            GlStateManager.translatef(left, top, 0);
            GlStateManager.scalef(size, size, 1);
            lines.accept(Minecraft.getInstance().textRenderer);
        });
    }
}
