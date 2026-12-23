package dev.gooseify.client.hud;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.setting.Colour;
import dev.gooseify.client.setting.Setting;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;

import java.util.List;
import java.util.function.BooleanSupplier;

/** How HUDs look. There's one for all of them, and each HUD can have its own instead. */
public final class HudStyle {
    public final Toggle panel;
    public final Colour background;
    public final Slider radius;
    public final Toggle outline;
    public final Colour outlineColour;
    public final Colour text;
    public final Colour label;
    public final Toggle shadow;
    public final Toggle bold;

    public HudStyle(String prefix, String group, BooleanSupplier shown) {
        panel = new Toggle(prefix + "panel", "Background", true).group(group).when(shown);
        background = new Colour(prefix + "background", "Background colour", 0xB3141415).group(group).when(() -> shown.getAsBoolean() && panel.on());
        radius = new Slider(prefix + "radius", "Corner radius", 5, 0, 12, 1).unit(" px").group(group).when(() -> shown.getAsBoolean() && panel.on());
        outline = new Toggle(prefix + "outline", "Outline", false).group(group).when(() -> shown.getAsBoolean() && panel.on());
        outlineColour = new Colour(prefix + "outline-colour", "Outline colour", 0x33EDEDED).group(group)
                .when(() -> shown.getAsBoolean() && panel.on() && outline.on());
        text = new Colour(prefix + "text", "Text colour", Theme.TEXT).group(group).when(shown);
        label = new Colour(prefix + "label", "Label colour", Theme.SOFT).group(group).when(shown);
        shadow = new Toggle(prefix + "shadow", "Text shadow", true).group(group).when(shown);
        bold = new Toggle(prefix + "bold", "Bold text", false).group(group).when(shown);
    }

    public List<Setting<?>> settings() {
        return List.of(panel, background, radius, outline, outlineColour, text, label, shadow, bold);
    }

    /** Without the ones about our own font, for a HUD whose words come in the game's. */
    public List<Setting<?>> boxSettings() {
        return List.of(panel, background, radius, outline, outlineColour, shadow);
    }

    public Weight weight() {
        return bold.on() ? Weight.STRONG : Weight.MEDIUM;
    }

    public void panel(Canvas c, float x, float y, float w, float h) {
        panel(c, x, y, w, h, background.argb());
    }

    public void panel(Canvas c, float x, float y, float w, float h, int colour) {
        if (!panel.on()) return;
        c.rect(x, y, w, h, radius.asFloat(), colour);
        if (outline.on()) c.border(x, y, w, h, radius.asFloat(), 1, outlineColour.argb());
    }

    /** Text with this style's shadow and weight. Returns its width. */
    public float write(Canvas c, String line, float x, float centreY, float size, int argb) {
        return write(c, line, x, centreY, size, weight(), argb);
    }

    /** The same in a weight of its own, for headings. */
    public float write(Canvas c, String line, float x, float centreY, float size, Weight weight, int argb) {
        return shadow.on() ? c.shadowText(line, x, centreY, size, weight, argb) : c.text(line, x, centreY, size, weight, argb);
    }
}
