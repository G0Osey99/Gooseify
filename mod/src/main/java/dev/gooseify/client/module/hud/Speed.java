package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.setting.Toggle;

import java.util.Locale;

public final class Speed extends TextHud {
    private static final int TICKS = 5;

    private final Toggle vertical = toggle("vertical", "Count up and down too", false);
    private final double[] moved = new double[TICKS];
    private int at;
    private String text = "0.00";

    public Speed() {
        super("speed", "Speed", "Blocks you move each second", Icons.WIND, Category.HUD, false, Spots.speed());
        keywords("velocity bps blocks per second");
        styled();
    }

    /** The average over a quarter of a second, so it can be read. */
    @Override
    public void tick() {
        double x = mc.player.x - mc.player.lastX, y = vertical.on() ? mc.player.y - mc.player.lastY : 0, z = mc.player.z - mc.player.lastZ;
        moved[at] = Math.sqrt(x * x + y * y + z * z);
        at = (at + 1) % TICKS;
        if (at != 0) return;
        double total = 0;
        for (double step : moved) total += step;
        text = String.format(Locale.ROOT, "%.2f", total * 20 / TICKS);
    }

    @Override
    protected String value(boolean sample) {
        return sample ? "5.61" : text;
    }

    @Override
    protected String label() {
        return "b/s";
    }
}
