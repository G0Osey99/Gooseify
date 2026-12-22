package dev.gooseify.client.hud;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.setting.Choice;
import dev.gooseify.client.util.Steady;

/** A readout of one value with a short label: 144 FPS, 32 ms. */
public abstract class TextHud extends HudModule {
    public static final float SIZE = 13, HEIGHT = 22, PADDING = 8, GAP = 4;

    public enum Layout {
        VALUE_FIRST("Value first"), LABEL_FIRST("Label first"), BRACKETS("[In brackets]"), VALUE_ONLY("Value only");

        private final String label;

        Layout(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    protected final Choice<Layout> format;
    private final Layout natural;
    private final Steady steady = new Steady();
    private String value = "", label = "";
    private float valueWidth, slot, labelWidth;
    private boolean labelFirst;

    protected TextHud(String id, String name, String about, char icon, Category category, boolean initiallyOn, Place place) {
        this(id, name, about, icon, category, initiallyOn, place, Layout.VALUE_FIRST);
    }

    protected TextHud(String id, String name, String about, char icon, Category category, boolean initiallyOn, Place place, Layout layout) {
        super(id, name, about, icon, category, initiallyOn, place);
        format = choice("format", "Layout", layout);
        natural = layout;
    }

    /** What to show now, or null for nothing. */
    protected abstract String value(boolean sample);

    protected abstract String label();

    protected int valueColour() {
        return style().text.argb();
    }

    @Override
    public boolean layout(Canvas c, boolean sample) {
        value = value(sample);
        if (value == null) return false;
        // Brackets go around whatever this HUD shows to begin with.
        Layout shape = format.is(Layout.BRACKETS) ? natural : format.get();
        label = shape == Layout.VALUE_ONLY ? "" : label();
        labelFirst = shape == Layout.LABEL_FIRST;
        if (format.is(Layout.BRACKETS)) {
            if (label.isEmpty()) value = "[" + value + "]";
            else if (labelFirst) {
                label = "[" + label;
                value = value + "]";
            } else {
                value = "[" + value;
                label = label + "]";
            }
        }
        var weight = style().weight();
        valueWidth = c.width(value, SIZE, weight);
        slot = sample ? valueWidth : steady.hold(valueWidth);
        labelWidth = c.width(label, SIZE, weight);
        width = PADDING * 2 + slot + (label.isEmpty() ? 0 : GAP + labelWidth);
        height = HEIGHT;
        return true;
    }

    @Override
    public void draw(Canvas c, boolean sample) {
        HudStyle style = style();
        style.panel(c, 0, 0, width, height);
        float mid = height / 2, spare = slot - valueWidth;
        // Any spare room goes on the value's far side, so the label never moves.
        float valueX = label.isEmpty() ? PADDING + spare / 2 : labelFirst ? PADDING + labelWidth + GAP : PADDING + spare;
        float labelX = labelFirst ? PADDING : PADDING + slot + GAP;
        style.write(c, value, valueX, mid, SIZE, valueColour());
        if (!label.isEmpty()) style.write(c, label, labelX, mid, SIZE, style.label.argb());
    }
}
