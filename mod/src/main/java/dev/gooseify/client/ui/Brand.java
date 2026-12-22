package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Art;
import dev.gooseify.client.gfx.Canvas;

public final class Brand {
    private Brand() {
    }

    /** The app icon, square. */
    public static void mark(Canvas c, float x, float y, float size) {
        c.picture(Art.picture("mark.png"), x, y, size, size, 0, 0, 1, 1, size * 0.22f, 0xFFFFFFFF);
    }

    /** The goose as a large quiet drawing behind a page. */
    public static void artwork(Canvas c, float x, float y, float size, int colour) {
        c.picture(Art.picture("goose.png"), x, y, size, size, 0, 0, 1, 1, 0, colour);
    }
}
