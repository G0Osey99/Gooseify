package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;
import net.minecraft.client.Minecraft;

public final class Fps extends TextHud {
    public Fps() {
        super("fps", "FPS", "Frames drawn each second", Icons.GAUGE, Category.HUD, true, Spots.fps());
        keywords("frames performance");
        styled();
    }

    @Override
    protected String value(boolean sample) {
        return Integer.toString(Minecraft.getCurrentFps());
    }

    @Override
    protected String label() {
        return "FPS";
    }
}
