package dev.gooseify.client.hypixel;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.HudStyle;

import java.util.ArrayList;
import java.util.List;

/** Pieces of text in different colours on one line. */
final class Runs {
    enum Mark { NONE, STRONG, UNDERLINE, STRIKE, BADGE, BAR }

    private record Run(String text, int colour, float gap, Mark mark) {
    }

    static final float SIZE = 13;
    private static final float BAR = 22, BADGE = 5;

    private final List<Run> runs = new ArrayList<>();
    /** Doesn't widen its column: it runs on over the empty cells beside it. */
    boolean loose;

    static Runs of(String text, int colour) {
        return new Runs().add(text, colour);
    }

    Runs add(String text, int colour) {
        return add(text, colour, 0, Mark.NONE);
    }

    Runs add(String text, int colour, float gap) {
        return add(text, colour, gap, Mark.NONE);
    }

    Runs add(String text, int colour, float gap, Mark mark) {
        runs.add(new Run(stars(text), colour, gap, mark));
        return this;
    }

    /** Another's pieces after these. */
    Runs add(Runs other, float gap) {
        for (int i = 0; i < other.runs.size(); i++) {
            Run run = other.runs.get(i);
            runs.add(i == 0 ? new Run(run.text, run.colour, run.gap + gap, run.mark) : run);
        }
        return this;
    }

    /** Where a figure goes while it's being looked up. */
    Runs bar() {
        return add("", 0x14EDEDED, 0, Mark.BAR);
    }

    Runs loose() {
        loose = true;
        return this;
    }

    boolean isEmpty() {
        return runs.isEmpty();
    }

    /** Hypixel's level stars as ours, which every size of our font has. */
    private static String stars(String text) {
        return text.replace('\u272b', Icons.STAR).replace('\u272a', Icons.STAR).replace('\u269d', Icons.STAR).replace('\u2725', Icons.STAR).replace('\u272f', Icons.STAR);
    }

    private static Weight weight(Run run, HudStyle style) {
        return run.mark == Mark.STRONG || run.mark == Mark.UNDERLINE ? Weight.STRONG : style.weight();
    }

    float width(Canvas c, HudStyle style) {
        float w = 0;
        for (Run run : runs) w += run.gap + (run.mark == Mark.BAR ? BAR : c.width(run.text, SIZE, weight(run, style)) + (run.mark == Mark.BADGE ? BADGE * 2 : 0));
        return w;
    }

    void draw(Canvas c, HudStyle style, float x, float y) {
        for (Run run : runs) {
            x += run.gap;
            if (run.mark == Mark.BAR) {
                c.rect(x, y - 3, BAR, 6, 3, run.colour);
                x += BAR;
                continue;
            }
            Weight weight = weight(run, style);
            float w = c.width(run.text, SIZE, weight);
            if (run.mark == Mark.BADGE) {
                c.rect(x, y - 8, w + BADGE * 2, 16, 4, Theme.alpha(run.colour, 0.18f));
                c.text(run.text, x + BADGE, y, SIZE, weight, run.colour);
                x += w + BADGE * 2;
                continue;
            }
            if (style.shadow.on()) c.shadowText(run.text, x, y, SIZE, weight, run.colour);
            else c.text(run.text, x, y, SIZE, weight, run.colour);
            if (run.mark == Mark.STRIKE) c.rect(x, y - 0.5f, w, 1, run.colour);
            if (run.mark == Mark.UNDERLINE) c.rect(x, y + 8, w, 1, run.colour);
            x += w;
        }
    }
}
