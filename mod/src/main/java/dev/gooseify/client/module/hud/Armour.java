package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.hud.HudStyle;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.setting.Choice;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.util.ItemIcon;
import dev.gooseify.client.util.Steady;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.util.ArrayList;
import java.util.List;

public final class Armour extends HudModule {
    public enum Direction {
        VERTICAL("Vertical"), HORIZONTAL("Horizontal");

        private final String label;

        Direction(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum Durability {
        PERCENT("94%"), NUMBER("342");

        private final String label;

        Durability(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private static final float ICON = 20, ROW = 22, PAD = 6, GAP = 5, SPREAD = 8, SIZE = TextHud.SIZE;

    /** Left is the share of durability left, or -1 for text that isn't about durability. */
    private record Piece(ItemStack stack, String text, float left) {
    }

    private final Choice<Direction> direction = choice("direction", "Layout", Direction.VERTICAL);
    private final Choice<Durability> durability = choice("durability", "Durability", Durability.PERCENT);
    private final Toggle held = toggle("held", "Held item", true);

    private final Steady texts = new Steady();
    private List<Piece> pieces = List.of(), shown = List.of();
    private float textWidth;
    private ItemStack[] sampleArmour;
    private ItemStack sampleHand;

    public Armour() {
        super("armour", "Armour status", "How worn your armour is", Icons.SHIELD, Category.HUD, true, Spots.armour());
        keywords("armor durability helmet chestplate held item sword tool");
        styled();
    }

    @Override
    public void tick() {
        pieces = pieces(mc.player.inventory.armor, held.on() ? mc.player.inventory.getSelectedItem() : null);
    }

    /** From the helmet down. The held item goes on the side that grows, so the armour stays where it is. */
    private List<Piece> pieces(ItemStack[] armour, ItemStack hand) {
        List<Piece> list = new ArrayList<>(5);
        boolean handFirst = (direction.is(Direction.VERTICAL) ? place.row : place.column) == 2;
        if (handFirst) piece(list, hand);
        for (int slot = 3; slot >= 0; slot--) piece(list, armour[slot]);
        if (!handFirst) piece(list, hand);
        return list;
    }

    private void piece(List<Piece> list, ItemStack stack) {
        if (stack == null) return;
        if (!stack.isDamageable()) {
            list.add(new Piece(stack, stack.size > 1 ? Integer.toString(stack.size) : "", -1));
            return;
        }
        int most = stack.getMaxDamage(), now = most - stack.getDamage();
        float left = (float) now / most;
        // Up, so it only says 0% when there's nothing left.
        list.add(new Piece(stack, durability.is(Durability.NUMBER) ? Integer.toString(now) : (int) Math.ceil(left * 100) + "%", left));
    }

    private List<Piece> sample() {
        if (sampleArmour == null) {
            sampleArmour = new ItemStack[]{worn(Items.DIAMOND_BOOTS, 0.12), worn(Items.DIAMOND_LEGGINGS, 0.31), worn(Items.IRON_CHESTPLATE, 0.64),
                    worn(Items.DIAMOND_HELMET, 0.06)};
            sampleHand = worn(Items.DIAMOND_SWORD, 0.03);
        }
        return pieces(sampleArmour, held.on() ? sampleHand : null);
    }

    private static ItemStack worn(Item item, double damage) {
        ItemStack stack = new ItemStack(item);
        stack.setDamage((int) (stack.getMaxDamage() * damage));
        return stack;
    }

    @Override
    public boolean layout(Canvas c, boolean sample) {
        shown = sample ? sample() : pieces;
        if (shown.isEmpty()) return false;
        textWidth = 0;
        for (Piece piece : shown) textWidth = Math.max(textWidth, c.width(piece.text, SIZE, style().weight()));
        if (!sample) textWidth = texts.hold(textWidth);
        float one = ICON + (textWidth > 0 ? GAP + textWidth : 0);
        if (direction.is(Direction.VERTICAL)) {
            width = PAD + one + PAD;
            height = shown.size() * ROW + 4;
        } else {
            width = PAD + shown.size() * (one + SPREAD) - SPREAD + PAD;
            height = ROW + 4;
        }
        return true;
    }

    @Override
    public void draw(Canvas c, boolean sample) {
        HudStyle style = style();
        style.panel(c, 0, 0, width, height);
        boolean vertical = direction.is(Direction.VERTICAL);
        float stepX = vertical ? 0 : ICON + (textWidth > 0 ? GAP + textWidth : 0) + SPREAD, stepY = vertical ? ROW : 0;
        for (int i = 0; i < shown.size(); i++) {
            ItemIcon.draw(c, shown.get(i).stack, PAD + stepX * i, 2 + stepY * i + (ROW - ICON) / 2, ICON);
        }
        for (int i = 0; i < shown.size(); i++) {
            Piece piece = shown.get(i);
            style.write(c, piece.text, PAD + stepX * i + ICON + GAP, 2 + stepY * i + ROW / 2, SIZE, colour(piece.left, style));
        }
    }

    /** The usual text colour while there's plenty, then amber, then red. */
    private static int colour(float left, HudStyle style) {
        if (left < 0 || left >= 0.5f) return style.text.argb();
        return left >= 0.25f ? Theme.mix(Theme.CAUTION, style.text.argb(), (left - 0.25f) * 4) : Theme.mix(Theme.BAD, Theme.CAUTION, (left - 0.08f) * 6);
    }
}
