package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.Place;
import dev.gooseify.client.module.Modules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Short messages that leave by themselves. They show where the player put the Alerts HUD. */
public final class Notices {
    public enum Kind { INFO, GOOD, CAUTION, BAD }

    public static final float WIDTH = 300, HEIGHT = 52;
    private static final float LINE = 16, GAP = 8;
    private static final long STAY = 4500, FADE = 180;
    private static final int MOST = 5;

    private static final class Notice {
        final char icon;
        final int colour;
        final String title;
        final String[] detail;
        final long since = System.currentTimeMillis(), stay;
        float y = Float.NaN;

        Notice(char icon, int colour, String title, String detail, long stay) {
            this.icon = icon;
            this.colour = colour;
            this.title = title;
            this.stay = stay;
            this.detail = detail.isEmpty() ? new String[0] : detail.split("\n", 4);
        }

        float height() {
            return HEIGHT + Math.max(0, detail.length - 1) * LINE;
        }

        void draw(Canvas c) {
            float height = height();
            c.rect(0, 0, WIDTH, height, 8, Theme.HUD_PANEL);
            c.border(0, 0, WIDTH, height, 8, 1, Theme.HAIRLINE);
            c.icon(icon, 22, height / 2, 17, colour);
            c.text(c.fit(title, WIDTH - 56, 13, Weight.STRONG), 42, detail.length == 0 ? HEIGHT / 2 : 18, 13, Weight.STRONG, Theme.TEXT);
            for (int i = 0; i < detail.length; i++) c.text(c.fit(detail[i], WIDTH - 56, 12, Weight.MEDIUM), 42, 35 + i * LINE, 12, Theme.SOFT);
        }
    }

    private static final List<Notice> SHOWN = new ArrayList<>();
    private static final Notice SAMPLE = new Notice(Icons.SHIELD_ALERT, Theme.CAUTION, "VoidWaddler is tagged", "Alerts show here", STAY);

    private Notices() {
    }

    /** From any thread. */
    public static void show(Kind kind, String title, String detail) {
        switch (kind) {
            case INFO -> show(Icons.INFO, Theme.SOFT, title, detail);
            case GOOD -> show(Icons.CIRCLE_CHECK, Theme.GOOD, title, detail);
            case CAUTION -> show(Icons.TRIANGLE_ALERT, Theme.CAUTION, title, detail);
            case BAD -> show(Icons.CIRCLE_X, Theme.BAD, title, detail);
        }
    }

    /** From any thread. The detail may have a few lines. */
    public static void show(char icon, int colour, String title, String detail) {
        show(icon, colour, title, detail, STAY);
    }

    /** The same, for as long as it takes to read in the middle of something else. */
    public static void show(char icon, int colour, String title, String detail, long stay) {
        Notice next = new Notice(icon, colour, title, detail, stay);
        synchronized (SHOWN) {
            SHOWN.removeIf(n -> n.title.equals(title) && Arrays.equals(n.detail, next.detail));
            SHOWN.add(next);
            while (SHOWN.size() > MOST) SHOWN.removeFirst();
        }
    }

    public static boolean isEmpty() {
        synchronized (SHOWN) {
            return SHOWN.isEmpty();
        }
    }

    /** A made-up one, for the HUD editor and the settings preview. */
    public static void drawSample(Canvas c) {
        SAMPLE.draw(c);
    }

    /** They stack away from the nearest edge. {@code corner} is how much of the top right something else covers. */
    public static void draw(Canvas c, Place place, float screenW, float screenH, float corner) {
        synchronized (SHOWN) {
            long now = System.currentTimeMillis();
            SHOWN.removeIf(n -> now - n.since > n.stay);
            if (SHOWN.isEmpty()) return;
            boolean still = Modules.GENERAL.reduceMotion.on(), up = place.row == 2;
            float total = -GAP;
            for (Notice n : SHOWN) total += n.height() + GAP;
            float size = total * place.scale, top = place.top(HEIGHT, screenH);
            if (place.column == 2 && place.row == 0) top = Math.max(top, corner);
            // A stack that would run off the screen moves back onto it.
            if (up) top = Math.max(top, size - HEIGHT * place.scale);
            else top = Math.max(0, Math.min(top, screenH - size));

            c.push(place.left(WIDTH, screenW), top, place.scale, 1);
            float used = 0;
            for (Notice n : SHOWN) {
                long age = now - n.since;
                float in = still ? 1 : Ui.easeOut(Math.min(1, age / (float) FADE));
                float out = still ? 1 : Math.min(1, (n.stay - age) / (float) FADE);
                float target = up ? HEIGHT - used - n.height() : used;
                n.y = Float.isNaN(n.y) || still ? target : n.y + (target - n.y) * 0.2f;
                // In from the side it's on.
                c.push((1 - in) * 16 * (place.column - 1), n.y, 1, Math.min(in, out));
                n.draw(c);
                c.pop();
                used += n.height() + GAP;
            }
            c.pop();
        }
    }
}
