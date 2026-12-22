package dev.gooseify.client.hypixel;

import dev.gooseify.client.config.Config;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.hud.Place;
import dev.gooseify.client.module.Category;
import dev.gooseify.core.game.Snapshot;

/** A HUD made from what the stats engine knows. It's worked out again only when that changes. */
abstract class PanelHud extends HudModule {
    private Panel panel;
    private Snapshot from;
    private int settings;
    private float scale;

    PanelHud(String id, String name, String about, char icon, boolean initiallyOn, Place place) {
        super(id, name, about, icon, Category.HYPIXEL, initiallyOn, place);
    }

    /** False for nothing to show. */
    protected abstract boolean build(Panel panel, Snapshot now, boolean sample);

    /** Whether it may show now, whatever there is to say. */
    protected boolean wanted() {
        return true;
    }

    @Override
    public final boolean layout(Canvas c, boolean sample) {
        if (!sample && (!StatsEngine.running() || !wanted())) return false;
        Snapshot now = sample ? Sample.snapshot() : StatsEngine.snapshot();
        if (now != from || settings != Config.changes() || scale != c.scale()) {
            from = now;
            settings = Config.changes();
            scale = c.scale();
            Panel next = new Panel();
            panel = build(next, now, sample) ? next : null;
            if (panel != null) panel.measure(c, style());
        }
        if (panel == null) return false;
        width = panel.width;
        height = panel.height;
        return true;
    }

    @Override
    public final void draw(Canvas c, boolean sample) {
        panel.draw(c, style());
    }

    static String clock(long seconds) {
        return seconds >= 3600 ? String.format("%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format("%d:%02d", seconds / 60, seconds % 60);
    }
}
