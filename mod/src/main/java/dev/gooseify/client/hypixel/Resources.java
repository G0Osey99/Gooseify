package dev.gooseify.client.hypixel;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.hud.HudStyle;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.hud.Spots;
import dev.gooseify.client.module.pvp.PvpMods;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.util.ItemIcon;
import dev.gooseify.client.util.Steady;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/** What the player is carrying to spend. */
final class Resources extends HudModule {
    private static final Item[] ITEMS = {Items.IRON_INGOT, Items.GOLD_INGOT, Items.DIAMOND, Items.EMERALD};
    private static final int[] SAMPLE = {42, 12, 4, 2};
    private static final float ICON = 18, PAD = 6, GAP = 4, BETWEEN = 10, ROW = 26;

    private final Toggle column = toggle("column", "One under another", false);
    private final Toggle zero = toggle("zero", "Show what you have none of", true);
    private final Toggle everywhere = toggle("everywhere", "Outside Bed Wars too", false);

    private final ItemStack[] icons = new ItemStack[ITEMS.length];
    private final Steady[] steady = new Steady[ITEMS.length];
    private final int[] counts = new int[ITEMS.length];
    private final String[] texts = new String[ITEMS.length];
    private final float[] widths = new float[ITEMS.length], slots = new float[ITEMS.length];

    Resources() {
        super("resources", "Resources", "Iron, gold, diamonds, emeralds", Icons.GEM, Category.HYPIXEL, true, Spots.resources());
        keywords("bed wars iron gold diamond emerald count inventory money");
        styled();
        for (int i = 0; i < ITEMS.length; i++) {
            steady[i] = new Steady();
            texts[i] = "0";
        }
    }

    @Override
    public void tick() {
        int[] now = new int[ITEMS.length];
        for (ItemStack stack : mc.player.inventory.items) {
            if (stack == null) continue;
            for (int i = 0; i < ITEMS.length; i++) if (stack.getItem() == ITEMS[i]) now[i] += stack.size;
        }
        for (int i = 0; i < ITEMS.length; i++) {
            if (now[i] == counts[i]) continue;
            counts[i] = now[i];
            texts[i] = Integer.toString(now[i]);
        }
    }

    private boolean shows(int i, boolean sample) {
        return sample || zero.on() || counts[i] > 0;
    }

    private String text(int i, boolean sample) {
        return sample ? Integer.toString(SAMPLE[i]) : texts[i];
    }

    @Override
    public boolean layout(Canvas c, boolean sample) {
        // The chat's tabs are where it starts out.
        if (!sample && !isMoved() && PvpMods.CHAT_TABS.shown()) return false;
        if (!sample && !everywhere.on() && !StatsEngine.inBedWars()) return false;
        int shown = 0;
        float total = 0, widest = 0;
        for (int i = 0; i < ITEMS.length; i++) {
            if (!shows(i, sample)) continue;
            shown++;
            widths[i] = c.width(text(i, sample), TextHud.SIZE, style().weight());
            slots[i] = sample ? widths[i] : steady[i].hold(widths[i]);
            total += ICON + GAP + slots[i];
            widest = Math.max(widest, slots[i]);
        }
        if (shown == 0) return false;
        width = column.on() ? PAD * 2 + ICON + GAP + widest + 2 : PAD * 2 + total + BETWEEN * (shown - 1) + 2;
        height = column.on() ? shown * 22 + 4 : ROW;
        return true;
    }

    @Override
    public void draw(Canvas c, boolean sample) {
        HudStyle style = style();
        style.panel(c, 0, 0, width, height);
        float x = PAD, y = column.on() ? 13 : height / 2;
        for (int i = 0; i < ITEMS.length; i++) {
            if (!shows(i, sample)) continue;
            if (icons[i] == null) icons[i] = new ItemStack(ITEMS[i]);
            ItemIcon.draw(c, icons[i], x, y - ICON / 2, ICON);
            style.write(c, text(i, sample), x + ICON + GAP, y, TextHud.SIZE, style.text.argb());
            if (column.on()) y += 22;
            else x += ICON + GAP + slots[i] + BETWEEN;
        }
    }
}
