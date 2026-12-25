package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.hud.Place;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.setting.Colour;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;

/** Four short lines around the crosshair when the server says a hit landed. It can't be moved. */
public final class HitMarker extends HudModule {
    private static final int EDGE = 0xB3000000;

    private final Slider length = slider("length", "Length", 5, 2, 12, 1).unit(" px");
    private final Slider gap = slider("gap", "Gap", 5, 0, 15, 1).unit(" px");
    private final Slider thickness = slider("thickness", "Thickness", 2, 1, 4, 1).unit(" px");
    private final Slider stay = slider("stay", "Shows for", 0.3, 0.1, 1, 0.05).unit(" s");
    private final Colour colour = colour("colour", "Colour", 0xFFFFFFFF);
    private final Toggle outline = toggle("outline", "Outline", true);

    private long at;

    public HitMarker() {
        super("hit-marker", "Hit marker", "Shows when your hit lands", Icons.TARGET, Category.PVP, false, new Place(1, 1, 0, 0));
        keywords("hitmarker crosshair damage arrow bow feedback");
    }

    @Override
    public boolean movable() {
        return false;
    }

    /** A hit or an arrow of the player's landed. */
    public void hit() {
        at = System.currentTimeMillis();
    }

    @Override
    public boolean layout(Canvas c, boolean sample) {
        if (!sample && left() <= 0) return false;
        width = height = (gap.asInt() + length.asInt() + thickness.asInt() + 1) * 2;
        return true;
    }

    /** From 1 when it has just landed to 0 when it's over. */
    private float left() {
        return 1 - (System.currentTimeMillis() - at) / (stay.asFloat() * 1000);
    }

    @Override
    public void draw(Canvas c, boolean sample) {
        // Whole pixels, or the steps blur.
        float s = c.scale(), pixel = (sample ? Math.max(1, Math.round(s)) : Crosshair.step()) / s;
        float x = width / 2, y = height / 2, middle = 0;
        if (!sample) {
            // The crosshair's middle can be the middle of a pixel. Then that pixel is left free between the two sides.
            float across = PvpMods.CROSSHAIR.middle(c.width()), down = PvpMods.CROSSHAIR.middle(c.height());
            x = c.localX((float) Math.floor(across));
            y = c.localY((float) Math.floor(down));
            middle = across % 1 == 0 ? 0 : 1f / Crosshair.step();
        }
        float fade = sample || Modules.GENERAL.reduceMotion.on() ? 1 : Math.clamp(left() * 2, 0f, 1f);
        c.push(x, y, pixel, fade);
        if (outline.on()) arms(c, 1, middle, EDGE);
        arms(c, 0, middle, colour.argb());
        c.pop();
    }

    /** A column of pixels at a time. No two overlap, so it can be see-through. {@code grow} is for the outline. */
    private void arms(Canvas c, int grow, float middle, int argb) {
        int t = thickness.asInt() + grow * 2, l = length.asInt(), from = gap.asInt() - grow;
        for (int column = 0; column < l + t - 1; column++) {
            int first = Math.max(0, column - t + 1), last = Math.min(l - 1, column);
            float out = from + column, near = from + first, tall = last - first + t;
            c.rect(middle + out, middle + near, 1, tall, argb);
            c.rect(middle + out, -near - tall, 1, tall, argb);
            c.rect(-out - 1, middle + near, 1, tall, argb);
            c.rect(-out - 1, -near - tall, 1, tall, argb);
        }
    }
}
