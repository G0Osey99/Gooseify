package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Colour;
import dev.gooseify.client.setting.Toggle;

import java.awt.Color;

public final class Glint extends Module {
    /** Argentum keeps a copy of each item model for each glint colour, so a rainbow has to have few of them. */
    private static final int RAINBOW_STEPS = 32;

    private final Toggle shown = toggle("shown", "Show the glint", true);
    private final Colour colour = add(new Colour("colour", "Colour", 0xFF8040CC, false)).when(shown::on);

    public Glint() {
        super("glint", "Glint colour", "The shimmer on enchanted items", Icons.WAND_SPARKLES, Category.VISUAL, false);
        keywords("enchantment enchant shine remove");
    }

    public boolean hidden() {
        return active() && !shown.on();
    }

    public int argb(int vanilla) {
        if (!active()) return vanilla;
        if (!colour.chroma()) return colour.argb();
        int step = (int) (System.currentTimeMillis() % 4000 * RAINBOW_STEPS / 4000);
        return Color.HSBtoRGB(step / (float) RAINBOW_STEPS, 0.65f, 1);
    }

    /** One of red, green and blue as the armour and icons take it, where Minecraft has a share of 0x8040CC. */
    public float channel(int shift, float vanilla) {
        if (!active()) return vanilla;
        float before = (0x8040CC >> shift & 255) / 255f;
        return (argb(0) >> shift & 255) / 255f * (vanilla / before);
    }
}
