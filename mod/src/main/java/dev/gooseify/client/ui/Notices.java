package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.Modules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

/** Short messages in the top right corner that leave by themselves. */
public final class Notices {
    public enum Kind { INFO, GOOD, CAUTION, BAD }

    private static final float WIDTH = 300, HEIGHT = 52, LINE = 16, GAP = 8, MARGIN = 12;
    private static final long STAY = 4500, FADE = 180;
    private static final int MOST = 5;

    private static final class Notice {
        final char icon;
        final int colour;
        final String title;
        final String[] detail;
        final long since = System.currentTimeMillis();
        float y = -1;

        Notice(char icon, int colour, String title, String detail) {
            this.icon = icon;
            this.colour = colour;
            this.title = title;
            this.detail = detail.isEmpty() ? new String[0] : detail.split("\n", 4);
        }

        float height() {
            return HEIGHT + Math.max(0, detail.length - 1) * LINE;
        }
    }

    private static final List<Notice> SHOWN = new ArrayList<>();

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
        Notice next = new Notice(icon, colour, title, detail);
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

    /** {@code top} is how much of the corner something else covers. */
    public static void draw(Canvas c, float screenW, float top) {
        synchronized (SHOWN) {
            long now = System.currentTimeMillis();
            float target = MARGIN + top;
            boolean still = Modules.GENERAL.reduceMotion.on();
            for (Iterator<Notice> it = SHOWN.iterator(); it.hasNext(); ) {
                Notice n = it.next();
                long age = now - n.since;
                if (age > STAY) {
                    it.remove();
                    continue;
                }
                float in = still ? 1 : Ui.easeOut(Math.min(1, age / (float) FADE));
                float out = still ? 1 : Math.min(1, (STAY - age) / (float) FADE);
                n.y = n.y < 0 || still ? target : n.y + (target - n.y) * 0.2f;
                c.push(screenW - MARGIN - WIDTH + (1 - in) * 16, n.y, 1, Math.min(in, out));
                float height = n.height();
                c.rect(0, 0, WIDTH, height, 8, Theme.HUD_PANEL);
                c.border(0, 0, WIDTH, height, 8, 1, Theme.HAIRLINE);
                boolean one = n.detail.length == 0;
                c.icon(n.icon, 22, height / 2, 17, n.colour);
                c.text(c.fit(n.title, WIDTH - 56, 13, Weight.STRONG), 42, one ? HEIGHT / 2 : 18, 13, Weight.STRONG, Theme.TEXT);
                for (int i = 0; i < n.detail.length; i++) c.text(c.fit(n.detail[i], WIDTH - 56, 12, Weight.MEDIUM), 42, 35 + i * LINE, 12, Theme.SOFT);
                c.pop();
                target += height + GAP;
            }
        }
    }
}
