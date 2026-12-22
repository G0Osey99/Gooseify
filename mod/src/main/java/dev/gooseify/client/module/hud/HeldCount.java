package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.hud.HudStyle;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.util.ItemIcon;
import dev.gooseify.client.util.Steady;
import net.minecraft.block.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/** How many of the held item the player has altogether, or arrows with a bow out. */
public final class HeldCount extends HudModule {
    private static final float ICON = 20, PAD = 6, GAP = 5;

    private final Steady steady = new Steady();
    private ItemStack icon, arrow, sampled;
    private int total;
    private String text = "";
    private float textWidth, slot;

    public HeldCount() {
        super("held-count", "Item count", "Your total of the held item", Icons.BLOCKS, Category.HUD, false, Spots.heldCount());
        keywords("block counter held arrows golden apple gapple wool total");
        styled();
    }

    @Override
    public void tick() {
        ItemStack held = mc.player.inventory.getSelectedItem();
        if (held != null && held.getItem() == Items.BOW) {
            if (arrow == null) arrow = new ItemStack(Items.ARROW);
            icon = arrow;
        } else {
            icon = held != null && held.getMaxSize() > 1 ? held : null;
        }
        if (icon == null) return;
        int count = 0;
        for (ItemStack stack : mc.player.inventory.items) if (stack != null && same(stack, icon)) count += stack.size;
        if (count != total || text.isEmpty()) {
            total = count;
            text = Integer.toString(count);
        }
    }

    /** The same thing in the same colour. Names and other tags don't matter. */
    private static boolean same(ItemStack a, ItemStack b) {
        Item item = a.getItem();
        return item == b.getItem() && a.getMetadata() == b.getMetadata();
    }

    @Override
    public boolean layout(Canvas c, boolean sample) {
        if (!sample && icon == null) return false;
        textWidth = c.width(sample ? "148" : text, TextHud.SIZE, style().weight());
        slot = sample ? textWidth : steady.hold(textWidth);
        width = PAD + ICON + GAP + slot + PAD + 2;
        height = 26;
        return true;
    }

    @Override
    public void draw(Canvas c, boolean sample) {
        if (sample && sampled == null) sampled = new ItemStack(Blocks.WOOL, 1, 14);
        HudStyle style = style();
        style.panel(c, 0, 0, width, height);
        ItemIcon.draw(c, sample ? sampled : icon, PAD, (height - ICON) / 2, ICON);
        style.write(c, sample ? "148" : text, PAD + ICON + GAP + (slot - textWidth), height / 2, TextHud.SIZE, style.text.argb());
    }
}
