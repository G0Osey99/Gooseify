package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;

import java.util.Locale;

/** Shows a distance. It has no say in how far the player can hit. */
public final class Reach extends TextHud {
    private double shown = Double.NaN;
    private String text = "";

    public Reach() {
        super("reach", "Reach display", "How far your last hit was", Icons.RULER, Category.HUD, false, Spots.reach(), Layout.LABEL_FIRST);
        keywords("distance hit range pvp");
        styled();
    }

    @Override
    protected String value(boolean sample) {
        double distance = sample ? 2.87 : Hits.TRACKER.distance(System.currentTimeMillis());
        if (Double.isNaN(distance)) return null;
        if (distance != shown) {
            shown = distance;
            text = String.format(Locale.ROOT, "%.2f", distance);
        }
        return text;
    }

    @Override
    protected String label() {
        return "Reach";
    }
}
