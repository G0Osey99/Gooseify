package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Slider;

public final class Fullbright extends Module {
    /** Enough to bring the darkest light level to white. */
    private static final float FULL = 15;

    private final Slider strength = slider("strength", "Brightness", 100, 0, 100, 5).unit("%").about("0% is your Brightness in Video Settings");

    public Fullbright() {
        super("fullbright", "Fullbright", "See in the dark", Icons.LIGHTBULB, Category.VISUAL, false);
        keywords("gamma brightness night vision light");
    }

    public float gamma(float vanilla) {
        if (!active()) return vanilla;
        float t = strength.asFloat() / 100;
        // Squared, because most of the difference is in the first few steps.
        return vanilla + (FULL - vanilla) * t * t;
    }
}
