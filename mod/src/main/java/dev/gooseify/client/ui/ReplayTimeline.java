package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.replay.CameraPath;
import dev.gooseify.client.replay.Lens;
import dev.gooseify.client.replay.Playback;
import dev.gooseify.client.replay.ReplayInfo.Mark;
import dev.gooseify.client.replay.Replays;

/** The line that shows where a replay is: with its marks and camera points on it, and the part a clip is made of. */
final class ReplayTimeline {
    /** A moment is best seen from a little before it. */
    static final int LEAD = 3000;
    /** How long a clip is before anyone changes it, the shortest it gets, and how much of the one of a moment comes after it. */
    private static final int CLIP = 10_000, SHORTEST = 500, AFTER = 3000;
    private static final int LINE = 0xFF3A3A3E;

    private final ReplayScreen screen;
    private final Playback replay = Playback.now();
    private final Span span = new Span(replay.length);
    private boolean wasPlaying, scrubbing;
    private long scrubbed, drawn = System.nanoTime();
    /** The time it had in the last frame, and how many seconds ago that was. */
    private int last;
    private float seconds;
    /** The part a clip is made of, in milliseconds. Below 0 while there's none. */
    private int clipFrom = -1, clipTo;

    ReplayTimeline(ReplayScreen screen) {
        this.screen = screen;
    }

    // --- The part for a clip ---

    boolean hasClip() {
        return clipFrom >= 0;
    }

    int clipFrom() {
        return clipFrom;
    }

    int clipTo() {
        return clipTo;
    }

    /** The end stays, unless that leaves nothing between them. */
    void startClip(int time) {
        clipFrom = Math.min(time, Math.max(0, replay.length - SHORTEST));
        if (clipTo < clipFrom + SHORTEST) clipTo = Math.min(replay.length, clipFrom + CLIP);
    }

    void endClip(int time) {
        clipTo = Math.max(time, Math.min(replay.length, SHORTEST));
        if (clipFrom < 0 || clipFrom > clipTo - SHORTEST) clipFrom = Math.max(0, clipTo - CLIP);
    }

    void clearClip() {
        clipFrom = -1;
        clipTo = 0;
    }

    /** From a while before a moment until just after it. */
    private void clipOf(Mark mark) {
        clipTo = Math.clamp(mark.at() + AFTER, Math.min(replay.length, SHORTEST), replay.length);
        clipFrom = Math.max(0, clipTo - CLIP);
    }

    // --- Drawing ---

    /** All that's left of the controls while the player looks around: a line along the bottom of the screen. */
    static void folded(Canvas c, Playback replay, float width, float height, float alpha) {
        c.push(0, 0, 1, alpha);
        c.rect(0, height - 5, width, 5, 0xCC141415);
        c.rect(0, height - 5, width * replay.time() / replay.length, 5, Theme.accent());
        for (Mark mark : replay.replay.info().marks) c.rect(width * Math.min(1, mark.at() / (float) replay.length) - 1.5f, height - 15, 3, 8, 1.5f, colour(mark.label()));
        c.pop();
    }

    void draw(Ui ui, float x, float mid, float w) {
        Canvas c = ui.c;
        int time = replay.time();
        long now = System.nanoTime();
        seconds = Math.min(0.1f, (now - drawn) / 1e9f);
        drawn = now;
        if (ui.wheel() != 0 && ui.hit(x - 6, mid - 20, w + 12, 40)) span.zoom(Math.clamp((c.localX(ui.mouseX) - x) / w, 0f, 1f), ui.wheel() / 120f);
        // Marks and camera points first: a press on one isn't also one on what is under it.
        boolean onMark = marks(ui, x, mid, w) | points(ui, x, mid, w);
        if (!onMark || ui.dragging()) onMark |= ends(ui, x, mid, w);
        onMark |= page(ui, x, mid, w);
        boolean was = scrubbing;
        scrubbing = !onMark && ui.drag("replay-time", x - 6, mid - 9, w + 12, 18) || was && ui.drag("replay-time", 0, 0, 0, 0);
        if (scrubbing && !was) {
            wasPlaying = replay.playing;
            replay.playing = false;
        }
        double wanted = under(ui, x, w, scrubbing);
        if (scrubbing || was) scrub(wanted, !scrubbing);
        if (was && !scrubbing) replay.playing = wasPlaying;
        // Another part can be looked at while it plays. It only turns the page once that ends, or after a jump.
        if (!scrubbing && !ui.dragging() && (span.has(last) || Math.abs(time - last) > 1000)) span.follow(time);
        last = time;
        boolean over = ui.hit(x - 6, mid - 9, w + 12, 18);
        float at = Math.clamp(span.of(scrubbing ? wanted : time), 0f, 1f), t = ui.ease("replay-time+over", scrubbing || over);
        c.rect(x, mid - 2, w, 4, 2, LINE);
        if (hasClip()) {
            float start = x + w * Math.clamp(span.of(clipFrom), 0f, 1f), end = x + w * Math.clamp(span.of(clipTo), 0f, 1f);
            c.rect(start, mid - 8, end - start, 16, 3, Theme.alpha(Theme.accent(), 0.28f));
            if (span.has(clipFrom)) c.rect(start - 1.5f, mid - 8, 3, 16, 1.5f, Theme.accent());
            if (span.has(clipTo)) c.rect(end - 1.5f, mid - 8, 3, 16, 1.5f, Theme.accent());
        }
        c.rect(x, mid - 2, Math.max(4, w * at), 4, 2, Theme.accent());
        if (scrubbing || span.has(time)) c.circle(x + w * at, mid, 5.5f + t * 1.5f, Theme.TEXT);
        if (scrubbing) ui.tip("replay-time?", Replays.clock((int) wanted));
        else if (over && !onMark) ui.tip("replay-time?", Replays.clock((int) wanted) + (span.isAll() ? "\nScroll to zoom in" : ""));
    }

    /** When the controls fold away with the mouse still on the line. */
    void letGo() {
        if (scrubbing) replay.playing = wasPlaying;
        scrubbing = false;
    }

    /** The time under the mouse. Past the ends of the line it moves on, to get to what isn't on it. */
    private double under(Ui ui, float x, float w, boolean held) {
        float part = (ui.c.localX(ui.mouseX) - x) / w, past = part < 0 ? part : Math.max(0, part - 1);
        if (held) span.move(Math.clamp(past, -0.2f, 0.2f) * span.shown() * 5 * seconds);
        return span.at(Math.clamp(part, 0f, 1f));
    }

    /** Every frame would be more than a slow computer can do for a long jump. */
    private void scrub(double wanted, boolean last) {
        if (!last && System.nanoTime() - scrubbed < 80_000_000L || Math.abs(wanted - replay.time()) < Playback.TICK) return;
        replay.to(wanted);
        scrubbed = System.nanoTime();
    }

    /** Which part of the replay is on the line, while it isn't all of it. Drag it to see another. */
    private boolean page(Ui ui, float x, float mid, float w) {
        if (span.isAll()) return false;
        float at = x + (float) (w * span.from() / span.length), wide = Math.max(12, (float) (w * span.shown() / span.length));
        boolean held = ui.drag("replay-page", x, mid + 15, w, 10), over = held || ui.hit(x, mid + 15, w, 10);
        if (held) span.move((ui.c.localX(ui.mouseX) - x) / w * span.length - span.shown() / 2 - span.from());
        ui.c.rect(x, mid + 19, w, 2, 1, LINE);
        ui.c.rect(at, mid + (over ? 18 : 18.5f), wide, over ? 4 : 3, 2, over ? Theme.TEXT : Theme.MUTED);
        return over;
    }

    /** The two ends of the clip, to drag. True if the mouse has one. */
    private boolean ends(Ui ui, float x, float mid, float w) {
        if (!hasClip() || scrubbing) return false;
        float start = x + w * span.of(clipFrom), end = x + w * span.of(clipTo);
        boolean from = span.has(clipFrom), to = span.has(clipTo);
        if (ui.drag("clip-to", to ? end - 5 : -99, mid - 9, 10, 18)) {
            clipTo = Math.clamp((int) under(ui, x, w, true), Math.min(replay.length, clipFrom + SHORTEST), replay.length);
            replay.playing = false;
            scrub(clipTo, ui.releasedNow());
            return true;
        }
        if (ui.drag("clip-from", from ? start - 5 : -99, mid - 9, 10, 18)) {
            clipFrom = Math.clamp((int) under(ui, x, w, true), 0, Math.max(0, clipTo - SHORTEST));
            replay.playing = false;
            scrub(clipFrom, ui.releasedNow());
            return true;
        }
        return to && ui.hit(end - 5, mid - 9, 10, 18) || from && ui.hit(start - 5, mid - 9, 10, 18);
    }

    /** True if the mouse is on one. */
    private boolean marks(Ui ui, float x, float mid, float w) {
        boolean on = false;
        Mark gone = null;
        for (Mark mark : replay.replay.info().marks) {
            int time = Math.min(mark.at(), replay.length);
            if (!span.has(time)) continue;
            float at = x + w * span.of(time);
            boolean over = !on && ui.hit(at - 4, mid - 18, 8, 13);
            ui.c.rect(at - 1.5f, mid - 15, 3, over ? 10 : 8, 1.5f, colour(mark.label()));
            if (!over) continue;
            on = true;
            ui.tip("mark+" + mark.at(), mark.label() + " at " + Replays.clock(mark.at()) + "\nClick to go there or make a clip of it. Right-click to remove");
            if (ui.clicked(at - 4, mid - 18, 8, 13)) {
                replay.to(mark.at() - LEAD);
                ui.openPopup("replay-mark", at - CARD_W / 2, mid - 30, CARD_W, 28, CARD_W, 106, () -> card(ui, mark));
            }
            if (ui.rightClicked(at - 4, mid - 18, 8, 13)) gone = mark;
        }
        if (gone != null) {
            replay.replay.info().marks.remove(gone);
            replay.changed = true;
        }
        return on;
    }

    private static final float CARD_W = 268;

    /** What a click on a mark gives, besides going there. */
    private void card(Ui ui, Mark mark) {
        Canvas c = ui.c;
        c.circle(20, 22, 4, colour(mark.label()));
        c.text(mark.label(), 32, 22, 13, Weight.STRONG, Theme.TEXT);
        c.right(Replays.clock(mark.at()), CARD_W - 14, 22, 13, Weight.MEDIUM, Theme.SOFT);
        c.text("With the camera you have now", 14, 43, 12, Theme.SOFT);
        if (ui.button("mark-clip", "Clip it", Icons.SCISSORS, 14, 60, 116, 32, Ui.Style.ACCENT, true)) {
            clipOf(mark);
            screen.film();
        }
        if (ui.button("mark-change", "Change it first", (char) 0, 138, 60, 116, 32, Ui.Style.PLAIN, true)) {
            clipOf(mark);
            screen.openClip();
        }
    }

    static int colour(String label) {
        return switch (label) {
            case "Final kill", "Kill" -> Theme.GOOD;
            case "Bed broken" -> Theme.CAUTION;
            case "You died" -> Theme.BAD;
            default -> Theme.TEXT;
        };
    }

    private boolean points(Ui ui, float x, float mid, float w) {
        boolean on = false;
        CameraPath.Point gone = null;
        for (CameraPath.Point point : replay.replay.info().path) {
            int time = Math.min(point.at(), replay.length);
            if (!span.has(time)) continue;
            float at = x + w * span.of(time);
            boolean over = !on && ui.hit(at - 6, mid + 4, 12, 11);
            ui.c.icon(Icons.DIAMOND, at, mid + 10, over ? 12 : 10, Theme.accent());
            if (!over) continue;
            on = true;
            ui.tip("point+" + point.at(), "Camera point at " + Replays.clock(point.at()) + "\nRight-click to remove");
            if (ui.clicked(at - 6, mid + 4, 12, 11)) {
                replay.to(point.at());
                replay.lens.mode = Lens.Mode.PATH;
            }
            if (ui.rightClicked(at - 6, mid + 4, 12, 11)) gone = point;
        }
        if (gone != null) {
            replay.replay.info().path.remove(gone);
            replay.changed = true;
        }
        return on;
    }
}
