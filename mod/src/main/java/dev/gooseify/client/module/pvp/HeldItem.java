package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Slider;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/** How big the item in your own hand is drawn, and where. An empty hand and maps stay as they are. */
public final class HeldItem extends Module {
    private final Slider size = slider("size", "Size", 80, 40, 150, 5).unit("%");
    private final Slider across = slider("across", "Left or right", 0, -50, 50, 1).group("Position").about("Higher is further right");
    private final Slider up = slider("up", "Down or up", 0, -50, 50, 1).group("Position").about("Higher is further up");
    private final Slider away = slider("away", "Closer or further", 0, -30, 100, 1).group("Position").about("Higher is further away");

    public HeldItem() {
        super("held-item", "Held item", "Its size, and where it sits", Icons.HAND, Category.VISUAL, false);
        keywords("sword hand small smaller item size scale position viewmodel view model");
    }

    private boolean changes(ItemStack held) {
        return active() && held != null && held.getItem() != Items.FILLED_MAP;
    }

    /** Before the hand moves: across, up and away are still as seen on the screen. */
    public void move(ItemStack held) {
        if (changes(held)) GlStateManager.translatef(across.asFloat() / 100, up.asFloat() / 100, -away.asFloat() / 100);
    }

    /** Once it's in the hand, so it shrinks towards the hand and not the middle of the screen. */
    public void resize(ItemStack held) {
        if (!changes(held)) return;
        float scale = size.asFloat() / 100;
        GlStateManager.scalef(scale, scale, scale);
    }
}
