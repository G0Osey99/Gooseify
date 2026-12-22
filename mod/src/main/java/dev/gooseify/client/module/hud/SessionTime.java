package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;

public final class SessionTime extends TextHud {
    public SessionTime() {
        super("session-time", "Session time", "Time since you joined", Icons.HOURGLASS, Category.HUD, false, Spots.session(), Layout.LABEL_FIRST);
        keywords("playtime played duration online");
        styled();
    }

    @Override
    protected String value(boolean sample) {
        return Words.time(sample ? 2537 : (System.currentTimeMillis() - Joined.at()) / 1000);
    }

    @Override
    protected String label() {
        return "Session";
    }
}
