package dev.gooseify.client.util;

import dev.gooseify.client.gfx.Canvas;
import net.minecraft.item.ItemStack;

/** An item in a square cell, at a whole multiple of its 16 pixels where that comes close, so its pixels stay even. */
public final class ItemIcon {
    private ItemIcon() {
    }

    public static void draw(Canvas c, ItemStack stack, float x, float y, float cell) {
        float size = pixels(cell * c.scale()) / c.scale();
        c.item(stack, x + (cell - size) / 2, y + (cell - size) / 2, size, false);
    }

    /** How many real pixels to draw it at, given the room for it. */
    public static float pixels(float wanted) {
        float even = 16 * (float) Math.floor(wanted / 16 + 0.3f);
        return even < wanted * 0.75f ? Math.round(wanted) : even;
    }
}
