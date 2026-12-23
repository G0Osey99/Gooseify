package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.util.Keys;

import java.util.List;
import java.util.function.Consumer;

/** Settings of the game, or of another mod, as a card of rows: what it's called at the left, its control at the right. */
final class Card {
    private static final float ROW = 58, SHORT_ROW = 44, VALUE_W = 104, TRACK_W = 150;

    interface Control {
        /** Ends at {@code right}, and is centred on {@code mid}. */
        void draw(float right, float mid);
    }

    /** One that isn't {@code available} is dim and can't be changed, but its tip still says what it is. */
    record Row(String id, String name, String about, String tip, float controlW, boolean available, Control control) {
        Row(String id, String name, String about, float controlW, Control control) {
            this(id, name, about, about, controlW, true, control);
        }

        Row when(boolean available) {
            return new Row(id, name, about, tip, controlW, available, control);
        }

        Row tip(String tip) {
            return new Row(id, name, about, tip, controlW, available, control);
        }

        float height() {
            return about.isEmpty() ? SHORT_ROW : ROW;
        }
    }

    private Card() {
    }

    static Row toggle(Ui ui, String id, String name, String about, boolean on, Consumer<Boolean> set) {
        return new Row(id, name, about, Ui.SWITCH_W, (right, mid) -> {
            boolean next = ui.toggle(id, on, right - Ui.SWITCH_W, mid - Ui.SWITCH_H / 2);
            if (next != on) set.accept(next);
        });
    }

    static Row choice(Ui ui, String id, String name, String about, String[] labels, int at, Consumer<Integer> set) {
        return new Row(id, name, about, SettingRows.CONTROL_W + 40, (right, mid) -> SettingRows.choice(ui, id, labels, at, right, mid - Ui.CONTROL / 2, set));
    }

    /** From 0 to 1, in {@code steps}. The arrow keys move the one under the mouse, since some have more steps than pixels. */
    static Row slider(Ui ui, String id, String name, String about, float at, int steps, String value, Consumer<Float> set) {
        return new Row(id, name, about, TRACK_W + VALUE_W + 7, (right, mid) -> {
            float top = mid - Ui.CONTROL / 2, x = right - VALUE_W - TRACK_W;
            float slid = ui.slider(id, at, x, top, TRACK_W);
            int before = Math.round(at * steps), next = slid == at ? before : Math.round(slid * steps);
            if (ui.hit(x - 300, mid - 22, right - x + 300, 44)) next += (ui.keyTyped(Keys.RIGHT) ? 1 : 0) - (ui.keyTyped(Keys.LEFT) ? 1 : 0);
            next = Math.clamp(next, 0, steps);
            if (next != before) set.accept((float) next / steps);
            ui.c.right(ui.c.fit(value, VALUE_W - 14, 13, Weight.MEDIUM), right, mid, 13, Weight.MEDIUM, Theme.SOFT);
        });
    }

    static Row button(Ui ui, String id, String name, String about, String label, Runnable then) {
        float w = Math.max(96, ui.buttonWidth(label, (char) 0));
        return new Row(id, name, about, w, (right, mid) -> {
            if (ui.button(id, label, right - w, mid - Ui.CONTROL / 2, w, Ui.CONTROL, Ui.Style.PLAIN)) then.run();
        });
    }

    /** Returns the height used. */
    static float draw(Ui ui, List<Row> rows, float x, float y, float w) {
        Canvas c = ui.c;
        float h = 0;
        for (Row row : rows) h += row.height();
        c.rect(x, y, w, h, 10, Theme.CARD);
        c.border(x, y, w, h, 10, 1, Theme.HAIRLINE);
        float at = y;
        for (Row row : rows) {
            if (at > y) c.hairline(x + SettingRows.PAD, at, w - SettingRows.PAD * 2, Theme.HAIRLINE);
            c.push(0, 0, 1, row.available ? 1 : 0.45f);
            SettingRows.label(ui, row.id, row.name, row.about, row.tip, x + SettingRows.PAD, at, w - SettingRows.PAD * 2 - row.controlW - 16, row.height());
            c.pop();
            ui.enable(row.available);
            row.control.draw(x + w - SettingRows.PAD, at + row.height() / 2);
            ui.enable(true);
            at += row.height();
        }
        return h;
    }

    /** What a few cards have in common. Returns the height used. */
    static float heading(Ui ui, String title, float x, float y) {
        ui.c.text(title, x + 2, y + 8, 13, Weight.STRONG, Theme.SOFT);
        return 24;
    }
}
