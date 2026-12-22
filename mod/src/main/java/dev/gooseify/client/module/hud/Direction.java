package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.hud.HudStyle;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;

/** A strip of compass that slides past as the player turns. */
public final class Direction extends HudModule {
    /** Degrees either side of the middle. */
    private static final float VIEW = 80;
    private static final float STRIP = 24;

    private final Slider wide = slider("width", "Width", 240, 160, 400, 10).unit(" px");
    private final Toggle degrees = toggle("degrees", "Degrees", false);

    public Direction() {
        super("direction", "Direction", "A compass that slides as you turn", Icons.COMPASS, Category.HUD, false, Spots.direction());
        keywords("compass facing north south heading yaw");
        styled();
    }

    @Override
    public boolean layout(Canvas c, boolean sample) {
        width = wide.asFloat();
        height = STRIP + (degrees.on() ? 16 : 0);
        return true;
    }

    @Override
    public void draw(Canvas c, boolean sample) {
        HudStyle style = style();
        style.panel(c, 0, 0, width, height);
        float heading = sample || mc.player == null ? 24 : Words.heading(mc.player.yaw);
        float middle = width / 2, perDegree = (middle - 4) / VIEW;
        for (int mark = 0; mark < 360; mark += 15) {
            float turn = Words.turn(heading, mark);
            if (Math.abs(turn) > VIEW) continue;
            float x = middle + turn * perDegree, fade = Math.min(1, (VIEW - Math.abs(turn)) / 24);
            if (mark % 45 != 0) {
                c.rect(x - 0.5f, STRIP / 2 - 2, 1, 4, Theme.alpha(style.label.argb(), fade * 0.7f));
                continue;
            }
            boolean main = mark % 90 == 0;
            String name = Words.compass(mark);
            float size = main ? 14 : 11;
            Weight weight = main ? Weight.STRONG : style.weight();
            float left = x - c.width(name, size, weight) / 2;
            int colour = Theme.alpha(main ? style.text.argb() : style.label.argb(), fade);
            if (style.shadow.on()) c.shadowText(name, left, STRIP / 2, size, weight, colour);
            else c.text(name, left, STRIP / 2, size, weight, colour);
        }
        // Where the player is looking.
        c.rect(middle - 1, 0, 2, 4, 1, style.text.argb());
        c.rect(middle - 1, STRIP - 4, 2, 4, 1, style.text.argb());
        if (degrees.on()) {
            String text = Math.round(heading) % 360 + "\u00b0";
            style.write(c, text, middle - (c.width(text, 12, style.weight()) - c.width("\u00b0", 12, style.weight())) / 2, STRIP + 6, 12, style.text.argb());
        }
    }
}
