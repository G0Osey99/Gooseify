package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Slider;

public final class HurtCamera extends Module {
    private final Slider strength = slider("strength", "Strength", 30, 0, 100, 5).unit("%").about("100% is as Minecraft has it");

    public HurtCamera() {
        super("hurt-camera", "Hurt camera", "How far a hit tilts the view", Icons.ACTIVITY, Category.VISUAL, false);
        keywords("no hurtcam shake damage tilt");
    }

    public float tilt(float vanilla) {
        return active() ? vanilla * strength.asFloat() / 100 : vanilla;
    }
}
