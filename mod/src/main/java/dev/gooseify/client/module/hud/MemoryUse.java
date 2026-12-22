package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;

import java.util.Locale;

public final class MemoryUse extends TextHud {
    private static final double GB = 1 << 30;

    private String text = "";
    private int ticks;

    public MemoryUse() {
        super("memory", "Memory", "Memory used, out of the limit", Icons.CPU, Category.HUD, false, Spots.memory());
        keywords("ram gb usage");
        styled();
    }

    @Override
    protected void onEnable() {
        ticks = 0;
    }

    @Override
    public void tick() {
        if (ticks++ % 20 != 0) return;
        Runtime java = Runtime.getRuntime();
        text = String.format(Locale.ROOT, "%.1f / %.1f", (java.totalMemory() - java.freeMemory()) / GB, java.maxMemory() / GB);
    }

    @Override
    protected String value(boolean sample) {
        return sample ? "1.2 / 3.0" : text;
    }

    @Override
    protected String label() {
        return "GB";
    }
}
