package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.util.Keys;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** A question over a screen: a title, some words, maybe some controls, and its answers. Enter gives the first one. */
final class Sheet {
    interface Body {
        void draw(Ui ui, float x, float y, float w);
    }

    private record Answer(String label, Ui.Style style, BooleanSupplier ready, Runnable then) {
    }

    private static final float W = 460, PAD = 24, LINE = 19, BUTTON = 38;

    private final String title, text;
    private final List<Answer> answers = new ArrayList<>();
    private final long opened = System.nanoTime();
    private Body body;
    private float bodyHeight, locked;
    private Runnable escape = () -> {
    };
    private boolean clickOnly;
    private String field;

    Sheet(String title, String text) {
        this.title = title;
        this.text = text;
    }

    Sheet body(float height, Body controls) {
        body = controls;
        bodyHeight = height;
        return this;
    }

    Sheet answer(String label, Ui.Style style, Runnable then) {
        return answer(label, style, () -> true, then);
    }

    Sheet answer(String label, Ui.Style style, BooleanSupplier ready, Runnable then) {
        answers.add(new Answer(label, style, ready, then));
        return this;
    }

    /** The one that changes nothing. */
    Sheet cancel() {
        return answer(Words.of("gui.cancel"), Ui.Style.PLAIN, () -> {
        });
    }

    /** What Escape does besides taking the question away. Null if it has to be answered. */
    Sheet escape(Runnable then) {
        escape = then;
        return this;
    }

    /** Typing goes into this field as soon as it's there. */
    Sheet typing(String id) {
        field = id;
        return this;
    }

    /** For a question that can come up while playing or typing: Enter doesn't answer it. */
    Sheet clickOnly() {
        clickOnly = true;
        return this;
    }

    /** No answers for this many seconds, so a click meant for the game doesn't give one. */
    Sheet lock(float seconds) {
        locked = seconds;
        return this;
    }

    private float age() {
        return (System.nanoTime() - opened) / 1e9f;
    }

    void draw(GooseScreen over, Ui ui, float width, float height) {
        Canvas c = ui.c;
        float t = Modules.GENERAL.reduceMotion.on() ? 1 : Ui.easeOut(age() / 0.16f);
        c.rect(0, 0, width, height, Theme.alpha(Theme.SCRIM, t));
        float w = Math.min(W, width - 16), inside = w - PAD * 2;
        List<String> heading = ui.wrap(title, 18, inside), lines = text.isEmpty() ? List.of() : ui.wrap(text, Ui.BODY, inside);
        // More than fits is only ever a server's own words, and the end of those matters least.
        float room = height - 32 - PAD * 2 - heading.size() * 24 - BUTTON - 40 - bodyHeight;
        if (lines.size() * LINE > room) lines = lines.subList(0, Math.max(1, (int) (room / LINE)));
        float h = PAD + heading.size() * 24 + (lines.isEmpty() ? 0 : 6 + lines.size() * LINE) + (body == null ? 0 : 16 + bodyHeight) + 20 + BUTTON + PAD;
        float grow = 0.985f + 0.015f * t;
        c.push((width - w * grow) / 2, (height - h * grow) / 2, grow, t);
        c.rect(-1, -1, w + 2, h + 2, 13, Theme.HAIRLINE_STRONG);
        c.rect(0, 0, w, h, 12, Theme.WINDOW);
        float y = PAD;
        for (String line : heading) {
            c.text(line, PAD, y + 10, 18, Weight.STRONG, Theme.TEXT);
            y += 24;
        }
        if (!lines.isEmpty()) y += 6;
        for (String line : lines) {
            c.text(line, PAD, y + LINE / 2, Ui.BODY, Theme.SOFT);
            y += LINE;
        }
        if (field != null) ui.focusAll(field);
        field = null;
        if (body != null) body.draw(ui, PAD, y + 16, inside);
        y = h - PAD - BUTTON;
        float each = (inside - 8 * (answers.size() - 1)) / answers.size(), x = PAD;
        Answer given = ui.entered() ? answers.getFirst() : null;
        for (Answer answer : answers) {
            boolean ready = age() >= locked && answer.ready.getAsBoolean();
            String label = c.fit(answer.label, each - 12, Ui.BODY, Weight.MEDIUM);
            if (ui.button("sheet+" + answer.label, label, (char) 0, x, y, each, BUTTON, answer.style, ready)) given = answer;
            x += each + 8;
        }
        c.pop();
        if (given != null) give(over, given);
    }

    private void give(GooseScreen over, Answer answer) {
        if (age() < locked || !answer.ready.getAsBoolean()) return;
        over.later(() -> {
            over.ask(null);
            answer.then.run();
        });
    }

    void keyPressed(GooseScreen over, int key) {
        if (key == Keys.RETURN || key == Keys.NUMPADENTER) {
            // Something that can't be undone takes a click too.
            if (!clickOnly && answers.getFirst().style != Ui.Style.DANGER) give(over, answers.getFirst());
        } else if (key == Keys.ESCAPE && escape != null) {
            over.later(() -> {
                over.ask(null);
                escape.run();
            });
        }
    }
}
