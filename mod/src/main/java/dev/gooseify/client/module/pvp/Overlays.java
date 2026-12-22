package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;

public final class Overlays extends Module {
    private final Slider fire = slider("fire", "Lower the fire", 50, 0, 100, 5).unit("%").about("When you're burning");
    private final Toggle pumpkin = toggle("pumpkin", "Hide the pumpkin", true).about("When you wear one");
    private final Toggle water = toggle("water", "Hide the water overlay", true).about("The texture over the screen. The fog stays");
    private final Slider vignette = slider("vignette", "Dark corners", 100, 0, 100, 5).unit("%").about("The world border's red warning always shows");

    public Overlays() {
        super("overlays", "Overlays", "Lower fire, no pumpkin", Icons.FLAME, Category.VISUAL, false);
        keywords("low fire pumpkin blur water vignette");
    }

    /** How far down to move the flames, in the screen effect's own units, where 1 is most of the screen. */
    public float fireDrop() {
        return active() ? fire.asFloat() / 100 * 0.4f : 0;
    }

    public boolean hidesPumpkin() {
        return active() && pumpkin.on();
    }

    public boolean hidesWater() {
        return active() && water.on();
    }

    public float vignette() {
        return active() ? vignette.asFloat() / 100 : 1;
    }
}
