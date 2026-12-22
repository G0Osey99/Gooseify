package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;

public final class Combo extends TextHud {
    public Combo() {
        super("combo", "Combo", "Your hits in a row", Icons.SWORDS, Category.HUD, false, Spots.combo(), Layout.LABEL_FIRST);
        keywords("counter hits streak pvp");
        styled();
    }

    @Override
    protected String value(boolean sample) {
        int combo = sample ? 4 : Hits.TRACKER.combo(System.currentTimeMillis());
        return combo == 0 ? null : Integer.toString(combo);
    }

    @Override
    protected String label() {
        return "Combo";
    }
}
