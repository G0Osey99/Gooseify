package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.setting.Choice;
import dev.gooseify.client.setting.Colour;
import dev.gooseify.client.setting.Key;
import dev.gooseify.client.setting.Picks;
import dev.gooseify.client.setting.Setting;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Text;
import dev.gooseify.client.setting.Toggle;

import java.awt.Color;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/** Draws a list of settings as grouped cards, one control for each type. */
public final class SettingRows {
    static final float PAD = 14, CONTROL_W = 190;
    private static final int[] PRESETS = {0xFFEDEDED, 0xFFA1A1A6, 0xFF6CB4FF, 0xFF7C8CFF, 0xFFB57BFF, 0xFFFF7BC0, 0xFFF0625F, 0xFFF5943B, 0xFFF2D14A, 0xFF4CC38A, 0xFF3CC8C8, 0xFF141415};

    private SettingRows() {
    }

    /** Returns the height used. */
    public static float draw(Ui ui, String owner, List<Setting<?>> settings, float x, float y, float w) {
        Map<String, List<Setting<?>>> groups = new LinkedHashMap<>();
        for (Setting<?> setting : settings) {
            if (setting.shown()) groups.computeIfAbsent(setting.group(), k -> new ArrayList<>()).add(setting);
        }
        float at = y;
        for (var group : groups.entrySet()) {
            if (!group.getKey().isEmpty()) {
                at += Card.heading(ui, group.getKey(), x, at);
            }
            at += card(ui, owner, group.getValue(), x, at, w) + 20;
        }
        return at - y;
    }

    /** All of them in one card, without a title. Returns the height used. */
    static float card(Ui ui, String owner, List<Setting<?>> settings, float x, float y, float w) {
        List<Setting<?>> shown = settings.stream().<Setting<?>>map(each -> each).filter(Setting::shown).toList();
        float h = 0, at = y;
        for (Setting<?> setting : shown) h += rowHeight(ui, setting, w);
        ui.c.rect(x, y, w, h, 10, Theme.CARD);
        ui.c.border(x, y, w, h, 10, 1, Theme.HAIRLINE);
        for (Setting<?> setting : shown) {
            float rowH = rowHeight(ui, setting, w);
            if (at > y) ui.c.hairline(x + PAD, at, w - PAD * 2, Theme.HAIRLINE);
            row(ui, owner + "." + setting.id, setting, x, at, w, rowH);
            at += rowH;
        }
        return h;
    }

    private static float rowHeight(Ui ui, Setting<?> setting, float w) {
        float h = setting.about().isEmpty() ? 44 : 58;
        return setting instanceof Picks picks ? h + chips(ui, null, picks, 0, 0, w - PAD * 2) + 4 : h;
    }

    private static final float CHIP = 28, CHIP_GAP = 6;
    private static float pressX, pressY;
    private static boolean moved;

    /** Lays the options out as chips and, given an id, draws them: click one to show or hide it, drag it to move it. */
    private static float chips(Ui ui, String id, Picks picks, float x, float y, float w) {
        Canvas c = ui.c;
        float atX = 0, atY = 0;
        String held = null, over = null;
        for (Picks.Option option : picks.inOrder()) {
            float chipW = c.width(option.label(), Ui.SMALL) + 34;
            if (atX > 0 && atX + chipW > w) {
                atX = 0;
                atY += CHIP + CHIP_GAP;
            }
            if (id != null) {
                float cx = x + atX, cy = y + atY;
                boolean on = picks.has(option.id()), hovered = ui.hit(cx, cy, chipW, CHIP);
                String mine = id + "+" + option.id();
                if (ui.clicked(cx, cy, chipW, CHIP)) {
                    pressX = ui.mouseX;
                    pressY = ui.mouseY;
                    moved = false;
                }
                if (ui.drag(mine, cx, cy, chipW, CHIP)) {
                    moved |= Math.abs(ui.mouseX - pressX) + Math.abs(ui.mouseY - pressY) > 6 * c.scale();
                    if (!ui.releasedNow()) held = option.id();
                    else if (!moved) picks.toggle(option.id());
                } else if (hovered) {
                    over = option.id();
                }
                boolean lifted = option.id().equals(held) && moved;
                c.rect(cx, cy, chipW, CHIP, 8, lifted ? Theme.RAISED_HOVER : on || hovered ? Theme.RAISED : Theme.CARD);
                c.border(cx, cy, chipW, CHIP, 8, 1, lifted ? Theme.accent() : Theme.HAIRLINE_STRONG);
                c.icon(on ? Icons.CHECK : Icons.PLUS, cx + 14, cy + CHIP / 2, 12, on ? Theme.accent() : Theme.MUTED);
                c.text(option.label(), cx + 25, cy + CHIP / 2, Ui.SMALL, on ? Theme.TEXT : Theme.SOFT);
                if (hovered && held == null) ui.tip(mine, option.about() + (on ? ". Drag to move it" : ""));
            }
            atX += chipW + CHIP_GAP;
        }
        if (held != null && moved && over != null && picks.has(held) && picks.has(over)) picks.move(held, over);
        return atY + CHIP;
    }

    private static void row(Ui ui, String id, Setting<?> setting, float x, float y, float w, float h) {
        Canvas c = ui.c;
        if (setting instanceof Picks picks) {
            float labelH = setting.about().isEmpty() ? 44 : 58;
            chips(ui, id, picks, x + PAD, y + labelH - 8, w - PAD * 2);
            h = labelH - 4;
        }
        float mid = y + h / 2, right = x + w - PAD;
        float labelW = w - PAD * 2 - (setting instanceof Picks ? 0 : setting instanceof Toggle ? Ui.SWITCH_W : CONTROL_W) - 16;
        label(ui, id, setting.name, setting.about(), setting.about(), x + PAD, y, labelW, h);
        // A right click puts one setting back.
        if (ui.rightClicked(x, y, w, h)) setting.reset();
        float top = mid - Ui.CONTROL / 2;
        switch (setting) {
            case Toggle s -> s.set(ui.toggle(id, s.on(), right - Ui.SWITCH_W, mid - Ui.SWITCH_H / 2));
            case Slider s -> {
                float trackW = 124, trackX = right - trackW - 6;
                float before = (float) ((s.get() - s.min) / (s.max - s.min));
                float after = ui.slider(id, before, trackX, top, trackW);
                if (after != before) s.set(s.min + after * (s.max - s.min));
                c.right(s.text(), trackX - 14, mid, 13, Weight.MEDIUM, Theme.SOFT);
            }
            case Choice<?> s -> choice(ui, id, s, right, top);
            case Colour s -> colour(ui, id, s, right, mid, top);
            case Key s -> ui.keyBox(id, s.get(), right - 130, top, 130, s::set);
            case Text s -> s.set(ui.field(id, s.get(), s.placeholder(), (char) 0, right - CONTROL_W, top, CONTROL_W, Ui.CONTROL, s.maxLength, s.isSecret()));
            case Picks s -> {
            }
            default -> throw new IllegalStateException("No control for " + setting.getClass());
        }
    }

    /** What a setting is called and, under it, what it does. The tip shows if it says more than fits. */
    static void label(Ui ui, String id, String name, String about, String tip, float x, float y, float w, float h) {
        Canvas c = ui.c;
        float mid = y + h / 2;
        if (about.isEmpty()) {
            String shown = c.fit(name, w, Ui.BODY, Weight.MEDIUM);
            c.text(shown, x, mid, Ui.BODY, Theme.TEXT);
            if (ui.hit(x, y, w, h)) ui.tip(id + "?", !tip.isEmpty() ? tip : shown.equals(name) ? "" : name);
            return;
        }
        c.text(c.fit(name, w, Ui.BODY, Weight.MEDIUM), x, mid - 9, Ui.BODY, Theme.TEXT);
        String shown = c.fit(about, w, Ui.SMALL, Weight.MEDIUM);
        c.text(shown, x, mid + 10, Ui.SMALL, Theme.MUTED);
        if (!shown.equals(tip) && ui.hit(x, y, w, h)) ui.tip(id + "?", tip);
    }

    private static void choice(Ui ui, String id, Choice<?> s, float right, float top) {
        String[] labels = new String[s.options.length];
        for (int i = 0; i < labels.length; i++) labels[i] = s.options[i].toString();
        choice(ui, id, labels, s.get().ordinal(), right, top, s::setIndex);
    }

    /** All of them side by side if they fit, otherwise a list to open. */
    static void choice(Ui ui, String id, String[] labels, int selected, float right, float top, Consumer<Integer> pick) {
        float widest = 0;
        for (String label : labels) widest = Math.max(widest, ui.c.width(label, Ui.SMALL));
        float segmentsW = Math.max(CONTROL_W * 0.7f, (widest + 20) * labels.length);
        if (labels.length <= 3 && segmentsW <= CONTROL_W + 40) {
            int next = ui.segments(id, labels, selected, right - segmentsW, top, segmentsW);
            if (next != selected) pick.accept(next);
        } else {
            ui.dropdown(id, labels, selected, right - CONTROL_W, top, CONTROL_W, pick);
        }
    }

    // --- Colour ---

    private static final float[] HSB = new float[3];  // the open picker's, so grey keeps its hue
    private static String hex = "";

    private static void colour(Ui ui, String id, Colour s, float right, float mid, float top) {
        Canvas c = ui.c;
        float w = 44, h = 24, x = right - w, y = mid - h / 2;
        checks(c, x, y, w, h, 7);
        c.rect(x, y, w, h, 7, s.argb());
        c.border(x, y, w, h, 7, 1, ui.hit(x, y, w, h) ? Theme.SOFT : Theme.HAIRLINE_STRONG);
        String label = s.chroma() ? "Chroma" : hex(s);
        c.right(label, x - 10, mid, 13, Weight.MEDIUM, Theme.MUTED);
        if (ui.clicked(x, y, w, h)) {
            int argb = s.get();
            Color.RGBtoHSB(argb >> 16 & 255, argb >> 8 & 255, argb & 255, HSB);
            hex = hex(s);
            float popH = s.hasOpacity() ? 306 : 284;
            ui.openPopup(id, x, y, w, h, 232, popH, () -> picker(ui, id, s));
        }
    }

    private static String hex(Colour s) {
        int argb = s.get();
        return argb >>> 24 == 255 ? String.format("#%06X", argb & 0xFFFFFF) : String.format("#%06X%02X", argb & 0xFFFFFF, argb >>> 24);
    }

    private static void picker(Ui ui, String id, Colour s) {
        Canvas c = ui.c;
        float x = 12, w = 208, y = 12, h = 130;
        int a = s.get() >>> 24;
        boolean changed = false;

        c.gradientAcross(x, y, w, h, 6, 0xFFFFFFFF, Color.HSBtoRGB(HSB[0], 1, 1));
        c.gradient(x, y, w, h, 6, 0x00000000, 0xFF000000);
        if (ui.drag(id + "+sv", x, y, w, h)) {
            HSB[1] = Math.clamp((c.localX(ui.mouseX) - x) / w, 0f, 1f);
            HSB[2] = 1 - Math.clamp((c.localY(ui.mouseY) - y) / h, 0f, 1f);
            changed = true;
        }
        float dotX = x + HSB[1] * w, dotY = y + (1 - HSB[2]) * h;
        c.circle(dotX, dotY, 7, 0xFFFFFFFF);
        c.circle(dotX, dotY, 5, s.get() | 0xFF000000);

        y += h + 12;
        for (int i = 0; i < 6; i++) {
            c.gradientAcross(x + w / 6 * i, y, w / 6, 10, 0, Color.HSBtoRGB(i / 6f, 1, 1), Color.HSBtoRGB((i + 1) / 6f, 1, 1));
        }
        if (ui.drag(id + "+h", x, y - 4, w, 18)) {
            HSB[0] = Math.clamp((c.localX(ui.mouseX) - x) / w, 0f, 0.9999f);
            changed = true;
        }
        knob(c, x + HSB[0] * w, y + 5, Color.HSBtoRGB(HSB[0], 1, 1));
        y += 22;

        if (s.hasOpacity()) {
            checks(c, x, y, w, 10, 0);
            c.gradientAcross(x, y, w, 10, 0, s.get() & 0xFFFFFF | 0x01000000, s.get() | 0xFF000000);
            if (ui.drag(id + "+a", x, y - 4, w, 18)) {
                a = Math.round(Math.clamp((c.localX(ui.mouseX) - x) / w, 0f, 1f) * 255);
                changed = true;
            }
            knob(c, x + a / 255f * w, y + 5, s.get() | 0xFF000000);
            y += 22;
        }

        float swatch = 16.5f;
        for (int i = 0; i < PRESETS.length; i++) {
            float sx = x + i * (w - swatch) / (PRESETS.length - 1);
            c.rect(sx, y, swatch - 2, swatch - 2, 4, PRESETS[i]);
            c.border(sx, y, swatch - 2, swatch - 2, 4, 1, Theme.HAIRLINE_STRONG);
            if (ui.clicked(sx, y, swatch - 2, swatch - 2)) {
                Color.RGBtoHSB(PRESETS[i] >> 16 & 255, PRESETS[i] >> 8 & 255, PRESETS[i] & 255, HSB);
                changed = true;
            }
        }
        y += 26;

        if (changed) {
            s.set(a << 24 | Color.HSBtoRGB(HSB[0], HSB[1], HSB[2]) & 0xFFFFFF);
            hex = hex(s);
        }
        String typed = ui.field(id + "+hex", hex, "#6CB4FF", (char) 0, x, y, w, Ui.CONTROL, 9);
        if (!typed.equals(hex)) {
            hex = typed;
            Integer parsed = parse(typed, a);
            if (parsed != null) {
                s.set(parsed);
                Color.RGBtoHSB(parsed >> 16 & 255, parsed >> 8 & 255, parsed & 255, HSB);
            }
        }
        y += 38;
        c.text("Chroma", x, y + Ui.SWITCH_H / 2, Ui.BODY, Theme.TEXT);
        boolean chroma = ui.toggle(id + "+chroma", s.chroma(), x + w - Ui.SWITCH_W, y);
        if (chroma != s.chroma()) {
            s.setChroma(chroma);
            dev.gooseify.client.config.Config.changed();
        }
    }

    private static Integer parse(String text, int alpha) {
        String digits = text.startsWith("#") ? text.substring(1) : text;
        if (!digits.toLowerCase(Locale.ROOT).matches("[0-9a-f]{6}([0-9a-f]{2})?")) return null;
        int rgb = Integer.parseInt(digits.substring(0, 6), 16);
        return (digits.length() == 8 ? Integer.parseInt(digits.substring(6), 16) : alpha) << 24 | rgb;
    }

    private static void knob(Canvas c, float x, float y, int colour) {
        c.circle(x, y, 8, 0xFFFFFFFF);
        c.circle(x, y, 6, colour | 0xFF000000);
    }

    /** The grey squares behind a see-through colour. */
    private static void checks(Canvas c, float x, float y, float w, float h, float radius) {
        c.rect(x, y, w, h, radius, 0xFF5A5A5E);
        if (radius > 0) return;
        for (float sx = x; sx < x + w - 1; sx += 10) c.rect(sx, y, 5, h / 2, 0xFF7A7A7E);
        for (float sx = x + 5; sx < x + w - 1; sx += 10) c.rect(sx, y + h / 2, 5, h / 2, 0xFF7A7A7E);
    }
}
