package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;

/** The large text a server puts in the middle of the screen. */
public final class Titles extends Module {
    private final Slider size = slider("size", "Size", 60, 25, 150, 5).unit("%");
    private final Slider lift = slider("lift", "Move up", 0, 0, 100, 5).unit("%").about("From the middle towards the top");
    private final Slider opacity = slider("opacity", "Opacity", 100, 10, 100, 5).unit("%");
    private final Toggle hide = toggle("hide", "Hide them", false).about("Also hides who won, and warnings");

    public Titles() {
        super("titles", "Titles", "Smaller text mid-screen", Icons.TYPE, Category.VISUAL, false);
        keywords("title subtitle big text middle victory scale");
    }

    public boolean hidden() {
        return active() && hide.on();
    }

    public float scale() {
        return active() ? size.asFloat() / 100 : 1;
    }

    /** How far up to draw them, for a screen this high. */
    public float lift(float height) {
        // Stops with the whole title on the screen.
        return active() ? lift.asFloat() / 100 * Math.max(0, height / 2 - 44 * scale()) : 0;
    }

    public int opacity(int vanilla) {
        return active() ? Math.round(vanilla * opacity.asFloat() / 100) : vanilla;
    }
}
