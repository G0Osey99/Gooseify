package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.util.Keys;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntToDoubleFunction;

/** Settings of the game, or of another mod, as a card of rows: what it's called at the left, its control at the right. */
final class Card {
    private static final float ROW = 58, SHORT_ROW = 44, PAIR_ROW = 42, VALUE_W = 88, TRACK_W = 150;

    interface Control {
        /** Ends at {@code right}, and is centred on {@code mid}. */
        void draw(float right, float mid);
    }

    /**
     * One that isn't {@code available} is dim and can't be changed, but its tip still says what it is. With {@code open},
     * all of it is a button. {@code words} are others to find it by. {@code reset} is there while it isn't what it is in a
     * new install, and makes it that.
     */
    record Row(String id, String name, String about, String tip, String words, float controlW, boolean available, Control control, Runnable open, Runnable reset) {
        Row(String id, String name, String about, float controlW, Control control) {
            this(id, name, about, about, "", controlW, true, control, null, null);
        }

        Row when(boolean available) {
            return new Row(id, name, about, tip, words, controlW, available, control, open, available ? reset : null);
        }

        Row tip(String tip) {
            return new Row(id, name, about, tip, words, controlW, available, control, open, reset);
        }

        Row words(String words) {
            return new Row(id, name, about, tip, words, controlW, available, control, open, reset);
        }

        Row reset(boolean changed, Runnable reset) {
            return new Row(id, name, about, tip, words, controlW, available, control, open, changed && available ? reset : null);
        }

        private float labelW(float w) {
            return w - controlW - (reset == null ? 0 : RESET);
        }

        /** The control, and what puts it back beside it. */
        private void draw(Ui ui, float right, float mid) {
            ui.enable(available);
            control.draw(right, mid);
            ui.enable(true);
            if (reset != null && back(ui, id, right - controlW, mid)) reset.run();
        }

        /** Whether every word of this is somewhere in it. The tip counts only if {@code deep}, because long ones mention a lot. */
        boolean matches(String search, boolean deep) {
            return matching(search, name + " " + about + " " + words + (deep ? " " + tip : ""));
        }

        float height() {
            return about.isEmpty() ? SHORT_ROW : ROW;
        }
    }

    /** A few rows that belong together. {@code pairs} are plain switches, two beside each other. */
    record Group(String title, boolean pairs, List<Row> rows) {
        Group(String title, Row... rows) {
            this(title, false, List.of(rows));
        }
    }

    private Card() {
    }

    /** The room it takes to put something back. */
    static final float RESET = 34;

    /** An arrow that puts a setting back, for left of its control. */
    static boolean back(Ui ui, String id, float right, float mid) {
        if (!ui.iconButton(id + "+reset", Icons.ROTATE_CCW, "Back to default", right - RESET, mid - Ui.CONTROL / 2, Ui.CONTROL, Theme.MUTED)) return false;
        ui.dropNumber(id);
        return true;
    }

    static boolean matching(String search, String text) {
        String all = text.toLowerCase(Locale.ROOT);
        for (String word : search.strip().toLowerCase(Locale.ROOT).split("\\s+")) if (!all.contains(word)) return false;
        return true;
    }

    static Row toggle(Ui ui, String id, String name, String about, boolean on, Consumer<Boolean> set) {
        return new Row(id, name, about, Ui.SWITCH_W, (right, mid) -> {
            boolean next = ui.toggle(id, on, right - Ui.SWITCH_W, mid - Ui.SWITCH_H / 2);
            if (next != on) set.accept(next);
        });
    }

    static Row choice(Ui ui, String id, String name, String about, String[] labels, int at, Consumer<Integer> set) {
        return new Row(id, name, about, SettingRows.choiceWidth(ui, labels), (right, mid) -> SettingRows.choice(ui, id, labels, at, right, mid - Ui.CONTROL / 2, set));
    }

    /**
     * From 0 to 1, in {@code steps}. The arrow keys move the one under the mouse, since some have more steps than pixels.
     * {@code numbers} has the number of each step, for typing one. Not a number if it only has a word.
     */
    static Row slider(Ui ui, String id, String name, String about, float at, int steps, String value, IntToDoubleFunction numbers, Consumer<Float> set) {
        return slider(ui, id, name, about, at, steps, value, Math.round(at * steps), steps + 1, numbers, i -> set.accept((float) i / steps), set);
    }

    /** One of {@code count} values, all of which can be typed, but which the slider itself can take several of in a step. */
    static Row slider(Ui ui, String id, String name, String about, float at, int steps, String value, int which, int count, IntToDoubleFunction numbers, IntConsumer pick, Consumer<Float> set) {
        return new Row(id, name, about, TRACK_W + VALUE_W + 20, (right, mid) -> {
            float top = mid - Ui.CONTROL / 2, x = right - TRACK_W - 6;
            float slid = ui.slider(id, at, x, top, TRACK_W);
            int before = Math.round(at * steps), next = slid == at ? before : Math.round(slid * steps);
            if (ui.hit(x - 400, mid - 22, right - x + 400, 44)) next += (ui.keyTyped(Keys.RIGHT) ? 1 : 0) - (ui.keyTyped(Keys.LEFT) ? 1 : 0);
            next = Math.clamp(next, 0, steps);
            if (next != before) set.accept((float) next / steps);
            double number = numbers.applyAsDouble(which);
            if (Double.isNaN(Numbers.at(which, count, numbers))) {
                ui.c.right(ui.c.fit(value, VALUE_W, 13, Weight.MEDIUM), x - 14, mid, 13, Weight.MEDIUM, Theme.SOFT);
                return;
            }
            ui.number(id, value, Double.isNaN(number) ? "" : Numbers.plain(number), x - 14 - VALUE_W, top, VALUE_W, typed -> {
                double wanted = Numbers.in(typed);
                if (!Double.isNaN(wanted)) pick.accept(Numbers.nearest(wanted, count, numbers));
            });
        });
    }

    static Row button(Ui ui, String id, String name, String about, String label, Runnable then) {
        float w = Math.max(96, ui.buttonWidth(label, (char) 0));
        return new Row(id, name, about, w, (right, mid) -> {
            if (ui.button(id, label, right - w, mid - Ui.CONTROL / 2, w, Ui.CONTROL, Ui.Style.PLAIN)) then.run();
        });
    }

    /** Leads to more settings. */
    static Row link(Ui ui, String id, String name, String about, Runnable open) {
        return new Row(id, name, about, about, "", 24, true, (right, mid) -> ui.c.icon(Icons.CHEVRON_RIGHT, right - 9, mid, 17, Theme.SOFT), open, null);
    }

    /** Only says something. */
    static Row fixed(Ui ui, String id, String name, String about, String value) {
        return new Row(id, name, about, SettingRows.CONTROL_W, (right, mid) -> ui.c.right(ui.c.fit(value, SettingRows.CONTROL_W, 13, Weight.MEDIUM), right, mid, 13, Weight.MEDIUM, Theme.SOFT));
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
            if (row.open != null) c.rect(x + 4, at + 4, w - 8, row.height() - 8, 6, Theme.alpha(Theme.RAISED, ui.ease(row.id, ui.hit(x, at, w, row.height()))));
            c.push(0, 0, 1, row.available ? 1 : 0.45f);
            SettingRows.label(ui, row.id, row.name, row.about, row.tip, x + SettingRows.PAD, at, row.labelW(w - SettingRows.PAD * 2 - 16), row.height());
            c.pop();
            row.draw(ui, x + w - SettingRows.PAD, at + row.height() / 2);
            if (row.open != null && ui.clicked(x, at, w, row.height())) row.open.run();
            at += row.height();
        }
        return h;
    }

    /** Every group under its title. Returns the height used. */
    static float groups(Ui ui, List<Group> groups, float x, float y, float w) {
        float at = y;
        for (Group group : groups) {
            if (group.rows.isEmpty()) continue;
            if (!group.title.isEmpty()) at += heading(ui, group.title, x, at);
            at += (group.pairs ? pairs(ui, group.rows, x, at, w) : draw(ui, group.rows, x, at, w)) + 20;
        }
        return at - y;
    }

    /** Two beside each other, read from left to right. What they do is only in their tip. */
    private static float pairs(Ui ui, List<Row> rows, float x, float y, float w) {
        Canvas c = ui.c;
        float half = w / 2, h = (rows.size() + 1) / 2 * PAIR_ROW;
        c.rect(x, y, w, h, 10, Theme.CARD);
        c.border(x, y, w, h, 10, 1, Theme.HAIRLINE);
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            float left = x + i % 2 * half, at = y + i / 2 * PAIR_ROW;
            if (i % 2 == 0 && i > 0) c.hairline(x + SettingRows.PAD, at, w - SettingRows.PAD * 2, Theme.HAIRLINE);
            c.push(0, 0, 1, row.available ? 1 : 0.45f);
            SettingRows.label(ui, row.id, row.name, "", row.tip, left + SettingRows.PAD, at, row.labelW(half - SettingRows.PAD * 2 - 12), PAIR_ROW);
            c.pop();
            row.draw(ui, left + half - SettingRows.PAD, at + PAIR_ROW / 2);
        }
        return h;
    }

    /** What a few cards have in common. Returns the height used. */
    static float heading(Ui ui, String title, float x, float y) {
        ui.c.text(title, x + 2, y + 8, 13, Weight.STRONG, Theme.SOFT);
        return 24;
    }
}
