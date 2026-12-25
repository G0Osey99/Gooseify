package dev.gooseify.client.ui;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.replay.CameraPath;
import dev.gooseify.client.replay.Filming;
import dev.gooseify.client.replay.Lens;
import dev.gooseify.client.replay.Playback;
import dev.gooseify.client.replay.ReplayInfo.Mark;
import dev.gooseify.client.replay.Replays;
import dev.gooseify.client.replay.Viewer;
import dev.gooseify.client.util.Keys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.client.options.KeyBinding;
import org.lwjgl.input.Keyboard;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

/** Watching a replay: the world with a bar of controls under it. The mouse stays free, and turns the camera while it's held. */
public final class ReplayScreen extends GooseScreen implements Viewer {
    private static final double[] SPEEDS = {0.1, 0.25, 0.5, 1, 2, 4, 8};
    private static final float BAR = 92, EDGE = 14, PAD = 14;
    private static final int JUMP = 5000;
    /** A moment is best seen from a little before it. */
    private static final int LEAD = 3000;
    /** Gone once the player has moved the camera. */
    private static boolean moved;

    private final Playback replay = Playback.now();
    private final Lens lens = replay.lens;
    private boolean hidden;
    /** Where the mouse was when it was last looked at, and how far it has gone since it was pressed. In pixels. */
    private float lastX, lastY, travelled;
    private boolean right, wasPlaying, scrubbing;
    private long scrubbed;
    private String watching = "";
    /** The part a clip is made of, in milliseconds. Below 0 while there's none. */
    private int clipFrom = -1, clipTo;
    private static final double[] PACES = {0.25, 0.5, 1, 2};
    private static final int CLIP = 10_000, SHORTEST = 500;
    private static int pace = 2;
    private static Filming.Shape shape = Filming.Shape.WIDE;

    /** From the menu. In a world, it leaves that first. */
    static void watch(Replays.Replay replay) {
        if (!(Minecraft.getInstance().screen instanceof GooseScreen screen)) return;
        if (Minecraft.getInstance().world != null) {
            screen.later("Leaving", () -> {
                PauseScreen.disconnect();
                Menu.open(Menu.REPLAYS);
                // Not in the same go: the server's last packets are still waiting, and they'd end up in the replay.
                watch(replay);
            });
            return;
        }
        screen.later("Opening the replay", () -> {
            try {
                Playback.open(replay);
                Minecraft.getInstance().openScreen(new ReplayScreen());
            } catch (IOException e) {
                Gooseify.LOG.warn("Can't watch {}", replay.file(), e);
                Notices.show(Notices.Kind.BAD, "Can't watch this replay",
                        e.getCause() instanceof OutOfMemoryError ? "There isn't enough memory for it" : "The file is damaged");
            }
        });
    }

    @Override
    protected float scale() {
        return WindowScreen.fitting(1080, 520);
    }

    @Override
    protected void close() {
        later(() -> {
            Playback.close();
            Menu.open(Menu.REPLAYS);
        });
    }

    // --- The camera ---

    @Override
    public void steer(float seconds) {
        if (asking() || ui.typing()) return;
        var options = minecraft.options;
        int forward = held(options.forwardKey) - held(options.backKey), side = held(options.rightKey) - held(options.leftKey),
                up = held(options.jumpKey) - held(options.sneakKey);
        if ((forward | side | up) != 0) moved = true;
        lens.fly(forward, side, up, seconds);
    }

    private static int held(KeyBinding key) {
        int code = key.getKeyCode();
        return code > 0 && Keyboard.isKeyDown(code) ? 1 : 0;
    }

    /** The mouse over the world: held turns the camera, a click watches someone, and the wheel goes nearer or faster. */
    private void world(Ui ui, float width, float height) {
        if (ui.rightClicked(0, 0, width, height)) {
            LivingEntity under = under(width, height);
            if (under != null) lens.watch(under, Lens.Mode.AROUND);
        }
        if (ui.wheel() != 0 && ui.hit(0, 0, width, height)) lens.wheel(ui.wheel() > 0 ? 1 : -1);
        boolean pressed = ui.clicked(0, 0, width, height), held = ui.drag("world", 0, 0, width, height);
        if (pressed) {
            travelled = 0;
            lastX = ui.mouseX;
            lastY = ui.mouseY;
        }
        if (!held) return;
        float dx = ui.mouseX - lastX, dy = ui.mouseY - lastY;
        lastX = ui.mouseX;
        lastY = ui.mouseY;
        travelled += Math.abs(dx) + Math.abs(dy);
        // The same as in the game, for the same distance.
        float slow = minecraft.options.mouseSensitivity * 0.6f + 0.2f, turn = slow * slow * slow * 8 * 0.15f;
        if (travelled > 4) {
            moved = true;
            lens.turn(dx * turn, dy * turn);
        } else if (ui.releasedNow()) {
            LivingEntity under = under(width, height);
            if (under != null) lens.watch(under, Lens.Mode.EYES);
        }
    }

    private LivingEntity under(float width, float height) {
        float x = ui.c.localX(ui.mouseX) / width * 2 - 1, y = ui.c.localY(ui.mouseY) / height * 2 - 1;
        return lens.under(x, y);
    }

    // --- Drawing ---

    @Override
    protected void draw(Ui ui, float width, float height) {
        // What's drawn now goes into the clip.
        if (Filming.on()) return;
        if (hidden) {
            replay.covered = 0;
            world(ui, width, height);
            return;
        }
        float barY = height - EDGE - BAR;
        replay.covered = (EDGE + BAR) * ui.c.scale();
        if (clipFrom >= 0 && shape == Filming.Shape.TALL) sides(ui.c, width, height);
        // First, so a press on the bar isn't one on the world behind it.
        bar(ui, EDGE, barY, width - EDGE * 2);
        if (!ui.hit(EDGE, barY, width - EDGE * 2, BAR)) world(ui, width, height);
        if (!moved) {
            String hint = "Hold the mouse to look round, and fly with your movement keys. Click a player to see what they saw";
            float w = ui.c.width(hint, 13) + 28;
            ui.c.rect((width - w) / 2, EDGE, w, 30, 8, Theme.HUD_PANEL);
            ui.c.centred(hint, width / 2, EDGE + 15, 13, Weight.MEDIUM, Theme.TEXT);
        }
    }

    /** Dims what a clip for a phone leaves out. */
    private static void sides(Canvas c, float width, float height) {
        float side = (width - height * shape.width / shape.height) / 2;
        if (side <= 0) return;
        c.rect(0, 0, side, height, Theme.SCRIM);
        c.rect(width - side, 0, side, height, Theme.SCRIM);
    }

    private void bar(Ui ui, float x, float y, float w) {
        Canvas c = ui.c;
        c.rect(x - 1, y - 1, w + 2, BAR + 2, 13, Theme.HAIRLINE_STRONG);
        c.rect(x, y, w, BAR, 12, Theme.HUD_PANEL);
        timeline(ui, x + PAD, y + 8, w - PAD * 2);
        float mid = y + 66;
        float left = camera(ui, x + PAD, mid);
        float rightEnd = right(ui, x + w - PAD, mid);
        float each = 32, gap = 4, wide = each * 6 + 40 + gap * 6;
        controls(ui, Math.clamp(x + (w - wide) / 2, left + 12, Math.max(left + 12, rightEnd - 12 - wide)), mid, each, gap);
    }

    private void timeline(Ui ui, float x, float y, float w) {
        Canvas c = ui.c;
        float side = 58, from = x + side, wide = w - side * 2, mid = y + 16;
        int time = replay.time();
        c.text(Replays.clock(time), x, mid, 13, Weight.STRONG, Theme.TEXT);
        c.right(Replays.clock(replay.length), x + w, mid, 13, Weight.MEDIUM, Theme.SOFT);

        // Marks and camera points first: a press on one isn't also one on the line under it.
        boolean onMark = marks(ui, from, mid, wide) | points(ui, from, mid, wide) | ends(ui, from, mid, wide);
        boolean was = scrubbing;
        scrubbing = !onMark && ui.drag("replay-time", from - 6, mid - 9, wide + 12, 18) || was && ui.drag("replay-time", 0, 0, 0, 0);
        if (scrubbing && !was) {
            wasPlaying = replay.playing;
            replay.playing = false;
        }
        double wanted = Math.clamp((c.localX(ui.mouseX) - from) / wide, 0f, 1f) * replay.length;
        if (scrubbing || was) {
            scrub(wanted, !scrubbing);
        }
        if (was && !scrubbing) replay.playing = wasPlaying;
        float at = (scrubbing ? (float) wanted : time) / replay.length;
        boolean over = ui.hit(from - 6, mid - 9, wide + 12, 18);
        float t = ui.ease("replay-time+over", scrubbing || over);
        c.rect(from, mid - 2, wide, 4, 2, 0xFF3A3A3E);
        if (clipFrom >= 0) {
            float start = from + wide * clipFrom / replay.length, end = from + wide * clipTo / replay.length;
            c.rect(start, mid - 8, end - start, 16, 3, Theme.alpha(Theme.accent(), 0.28f));
            c.rect(start - 1.5f, mid - 8, 3, 16, 1.5f, Theme.accent());
            c.rect(end - 1.5f, mid - 8, 3, 16, 1.5f, Theme.accent());
        }
        c.rect(from, mid - 2, Math.max(4, wide * at), 4, 2, Theme.accent());
        c.circle(from + wide * at, mid, 5.5f + t * 1.5f, Theme.TEXT);
        if (over && !onMark && !scrubbing) ui.tip("replay-time?", Replays.clock((int) wanted));
    }

    /** Every frame would be more than a slow computer can do for a long jump. */
    private void scrub(double wanted, boolean last) {
        if (!last && System.nanoTime() - scrubbed < 80_000_000L || Math.abs(wanted - replay.time()) < Playback.TICK) return;
        replay.to(wanted);
        scrubbed = System.nanoTime();
    }

    /** The two ends of the clip, to drag. True if the mouse has one. */
    private boolean ends(Ui ui, float x, float mid, float w) {
        if (clipFrom < 0 || scrubbing) return false;
        int at = (int) (Math.clamp((ui.c.localX(ui.mouseX) - x) / w, 0f, 1f) * replay.length);
        float start = x + w * clipFrom / replay.length, end = x + w * clipTo / replay.length;
        boolean over = ui.hit(end - 5, mid - 9, 10, 18) || ui.hit(start - 5, mid - 9, 10, 18);
        if (ui.drag("clip-to", end - 5, mid - 9, 10, 18)) {
            clipTo = Math.clamp(at, Math.min(replay.length, clipFrom + SHORTEST), replay.length);
            replay.playing = false;
            scrub(clipTo, ui.releasedNow());
            return true;
        }
        if (ui.drag("clip-from", start - 5, mid - 9, 10, 18)) {
            clipFrom = Math.clamp(at, 0, Math.max(0, clipTo - SHORTEST));
            replay.playing = false;
            scrub(clipFrom, ui.releasedNow());
            return true;
        }
        return over;
    }

    /** True if the mouse is on one. */
    private boolean marks(Ui ui, float x, float mid, float w) {
        boolean on = false;
        Mark gone = null;
        for (Mark mark : replay.replay.info().marks) {
            float at = x + w * Math.min(1, mark.at() / (float) replay.length);
            boolean over = !on && ui.hit(at - 4, mid - 17, 8, 14);
            ui.c.rect(at - 1.5f, mid - 14, 3, over ? 10 : 8, 1.5f, colour(mark.label()));
            if (!over) continue;
            on = true;
            ui.tip("mark+" + mark.at(), mark.label() + " at " + Replays.clock(mark.at()) + "\nRight-click to remove");
            if (ui.clicked(at - 4, mid - 17, 8, 14)) replay.to(mark.at() - LEAD);
            if (ui.rightClicked(at - 4, mid - 17, 8, 14)) gone = mark;
        }
        if (gone != null) {
            replay.replay.info().marks.remove(gone);
            replay.changed = true;
        }
        return on;
    }

    private static int colour(String label) {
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
            float at = x + w * Math.min(1, point.at() / (float) replay.length);
            boolean over = !on && ui.hit(at - 6, mid + 4, 12, 12);
            ui.c.icon(Icons.DIAMOND, at, mid + 10, over ? 12 : 10, Theme.accent());
            if (!over) continue;
            on = true;
            ui.tip("point+" + point.at(), "Camera point at " + Replays.clock(point.at()) + "\nRight-click to remove");
            if (ui.clicked(at - 6, mid + 4, 12, 12)) {
                replay.to(point.at());
                lens.mode = Lens.Mode.PATH;
            }
            if (ui.rightClicked(at - 6, mid + 4, 12, 12)) gone = point;
        }
        if (gone != null) {
            replay.replay.info().path.remove(gone);
            replay.changed = true;
        }
        return on;
    }

    /** What the camera does. Returns where it ends. */
    private float camera(Ui ui, float x, float mid) {
        boolean path = !replay.replay.info().path.isEmpty();
        String[] modes = path ? new String[]{"Eyes", "Around", "Free", "Path"} : new String[]{"Eyes", "Around", "Free"};
        float w = modes.length * 54 + 4;
        int now = lens.mode.ordinal(), next = ui.segments("replay-camera", modes, Math.min(now, modes.length - 1), x, mid - 14, w);
        if (next != now) {
            if (next == Lens.Mode.FREE.ordinal()) lens.free();
            else lens.mode = Lens.Mode.values()[next];
        }
        x += w + 6;
        LivingEntity watched = lens.watched();
        if (watched != null) watching = watched.getName();
        float nameW = 146;
        boolean over = ui.hit(x, mid - 14, nameW, 28);
        ui.c.rect(x, mid - 14, nameW, 28, 8, Theme.mix(Theme.RAISED, Theme.RAISED_HOVER, ui.ease("replay-who", over || ui.popupOpen("replay-who"))));
        if (watched instanceof PlayerEntity player) face(ui, player, x + 7, mid - 8, 16);
        ui.c.text(ui.c.fit(watching.isEmpty() ? "Nobody" : watching, nameW - 52, 13, Weight.MEDIUM), x + 29, mid, 13, watched == null ? Theme.MUTED : Theme.TEXT);
        ui.c.icon(Icons.CHEVRON_UP, x + nameW - 14, mid, 13, Theme.MUTED);
        if (over && watched == null) ui.tip("replay-who?", "Out of sight at this moment");
        if (ui.clicked(x, mid - 14, nameW, 28)) people(ui, x, mid - 14, nameW);
        x += nameW + 4;
        if (ui.iconButton("replay-lens", Icons.VIDEO, "Camera", x, mid - 16, 32, Theme.SOFT)) {
            ui.openPopup("replay-lens", x, mid - 16, 32, 32, 300, 196, () -> lensPanel(ui));
        }
        return x + 32;
    }

    private void people(Ui ui, float x, float y, float w) {
        List<PlayerEntity> players = replay.players();
        float row = 30, wide = 210, tall = Math.min(8.5f, players.size()) * row + 8;
        ui.openPopup("replay-who", x, y, w, 28, wide, tall, () -> {
            ui.beginScroll("replay-people", 0, 4, wide, tall - 8);
            for (int i = 0; i < players.size(); i++) {
                PlayerEntity player = players.get(i);
                float at = 4 + i * row;
                boolean over = ui.hit(4, at, wide - 8, row);
                if (over) ui.c.rect(4, at, wide - 8, row, 6, Theme.RAISED);
                face(ui, player, 12, at + 7, 16);
                String name = player.getNetworkId() == replay.recorder() ? player.getName() + " (recorded it)" : player.getDisplayName().getFormattedString();
                ui.c.text(ui.c.fit(name, wide - 50, 13, Weight.MEDIUM), 36, at + row / 2, 13, Theme.TEXT);
                if (ui.clicked(4, at, wide - 8, row)) {
                    lens.watch(player, lens.mode == Lens.Mode.AROUND ? Lens.Mode.AROUND : Lens.Mode.EYES);
                    ui.closePopup();
                }
            }
            ui.endScroll("replay-people", 0, 4, wide, tall - 8, players.size() * row);
        });
    }

    private void face(Ui ui, PlayerEntity player, float x, float y, float size) {
        PlayerInfo info = replay.info(player);
        if (info != null) ui.c.face(info.getSkinTexture(), x, y, size, 3);
    }

    private void lensPanel(Ui ui) {
        Canvas c = ui.c;
        c.text("Field of view", 14, 24, 13, Theme.TEXT);
        lens.fov = 10 + Math.round(ui.slider("replay-fov", (lens.fov - 10) / 100, 130, 10, 110) * 100);
        c.right(Math.round(lens.fov) + "", 286, 24, 13, Weight.MEDIUM, Theme.SOFT);
        c.text("Flying speed", 14, 58, 13, Theme.TEXT);
        // Each step of the slider is so many times faster, not so much faster.
        float at = (float) (Math.log(lens.speed) / Math.log(200));
        float moved = ui.slider("replay-speed", at, 130, 44, 110);
        if (Math.abs(moved - at) > 0.001f) lens.speed = (float) Math.pow(200, moved);
        c.right(Math.round(lens.speed) + "", 286, 58, 13, Weight.MEDIUM, Theme.SOFT);
        c.hairline(14, 82, 272, Theme.HAIRLINE);
        int points = replay.replay.info().path.size();
        c.text("Camera path", 14, 102, 13, Weight.STRONG, Theme.TEXT);
        c.text(points == 0 ? "Points it flies through on its own" : points == 1 ? "1 point. Add one at another time" : points + " points", 14, 120, 12, Theme.SOFT);
        if (ui.button("point-add", "Add a point here", Icons.PLUS, 14, 144, 160, 34, Ui.Style.ACCENT, true)) addPoint();
        if (ui.button("point-clear", "Clear", (char) 0, 182, 144, 104, 34, Ui.Style.PLAIN, points > 0)) {
            replay.replay.info().path.clear();
            replay.changed = true;
            if (lens.mode == Lens.Mode.PATH) lens.free();
        }
    }

    private void controls(Ui ui, float x, float mid, float each, float gap) {
        float top = mid - each / 2;
        if (ui.iconButton("mark-before", Icons.SKIP_BACK, "Moment before", x, top, each, Theme.SOFT)) moment(-1);
        x += each + gap;
        if (ui.iconButton("tick-back", Icons.STEP_BACK, "One tick back (,)", x, top, each, Theme.SOFT)) replay.step(-1);
        x += each + gap;
        if (ui.iconButton("jump-back", Icons.REWIND, "5 seconds back (\u2190)", x, top, each, Theme.SOFT)) replay.to(replay.time() - JUMP);
        x += each + gap;
        if (ui.button("play", "", replay.playing ? Icons.PAUSE : Icons.PLAY, x, mid - 18, 40, 36, Ui.Style.ACCENT, true)) play();
        x += 40 + gap;
        if (ui.iconButton("jump-on", Icons.FAST_FORWARD, "5 seconds on (\u2192)", x, top, each, Theme.SOFT)) replay.to(replay.time() + JUMP);
        x += each + gap;
        if (ui.iconButton("tick-on", Icons.STEP_FORWARD, "One tick on (.)", x, top, each, Theme.SOFT)) replay.step(1);
        x += each + gap;
        if (ui.iconButton("mark-after", Icons.SKIP_FORWARD, "Next moment", x, top, each, Theme.SOFT)) moment(1);
    }

    /** From right to left. Returns where it begins. */
    private float right(Ui ui, float x, float mid) {
        float top = mid - 16;
        x -= 32;
        if (ui.iconButton("replay-leave", Icons.X, "Leave (Esc)", x, top, 32, Theme.SOFT)) close();
        x -= 34;
        if (ui.iconButton("replay-help", Icons.CIRCLE_HELP, "Keys", x, top, 32, Theme.SOFT)) {
            ui.openPopup("replay-help", x, top, 32, 32, 330, KEYS.length * 25 + 16, () -> help(ui));
        }
        x -= 34;
        if (ui.iconButton("replay-shown", Icons.EYE, "What's shown", x, top, 32, Theme.SOFT)) {
            ui.openPopup("replay-shown", x, top, 32, 32, 290, 116, () -> shown(ui));
        }
        x -= 34;
        if (ui.iconButton("replay-mark", Icons.FLAG, "Mark this moment (M)", x, top, 32, Theme.SOFT)) mark();
        x -= 34;
        if (ui.iconButton("replay-clip", Icons.SCISSORS, "Make a clip", x, top, 32, clipFrom >= 0 ? Theme.accent() : Theme.SOFT)) {
            if (clipFrom < 0) clipTo(replay.time());
            ui.openPopup("replay-clip", x, top, 32, 32, 330, 252, () -> clip(ui));
        }
        x -= 74;
        String[] labels = new String[SPEEDS.length];
        for (int i = 0; i < labels.length; i++) labels[i] = label(SPEEDS[i]);
        ui.dropdown("replay-rate", labels, speed(), x, mid - 14, 68, i -> replay.speed = SPEEDS[i]);
        return x;
    }

    private static String label(double speed) {
        return (speed == Math.rint(speed) ? String.valueOf((int) speed) : String.valueOf(speed)) + "x";
    }

    private int speed() {
        for (int i = 0; i < SPEEDS.length; i++) if (SPEEDS[i] == replay.speed) return i;
        return 3;
    }

    private void clip(Ui ui) {
        Canvas c = ui.c;
        float y = 24;
        c.text("Starts at", 14, y, 13, Theme.TEXT);
        c.right(Replays.clock(clipFrom), 200, y, 13, Weight.MEDIUM, Theme.SOFT);
        if (ui.button("clip-from-here", "Here (I)", 214, y - 14, 102, 28, Ui.Style.PLAIN)) clipFrom(replay.time());
        y += 36;
        c.text("Ends at", 14, y, 13, Theme.TEXT);
        c.right(Replays.clock(clipTo), 200, y, 13, Weight.MEDIUM, Theme.SOFT);
        if (ui.button("clip-to-here", "Here (O)", 214, y - 14, 102, 28, Ui.Style.PLAIN)) clipTo(replay.time());
        y += 38;
        c.text("Shape", 14, y, 13, Theme.TEXT);
        shape = Filming.Shape.values()[ui.segments("clip-shape", new String[]{"Wide", "For phones"}, shape.ordinal(), 100, y - 14, 216)];
        y += 38;
        c.text("Speed", 14, y, 13, Theme.TEXT);
        String[] labels = new String[PACES.length];
        for (int i = 0; i < labels.length; i++) labels[i] = label(PACES[i]);
        pace = ui.segments("clip-pace", labels, pace, 100, y - 14, 216);
        c.hairline(14, y + 26, 302, Theme.HAIRLINE);
        y += 46;
        int seconds = Math.max(1, Math.round(plan().length() / 1000f));
        c.text((seconds == 1 ? "1 second" : seconds < 60 ? seconds + " seconds" : Replays.clock(seconds * 1000)) + " of video, from the camera you have now", 14, y, 12, Theme.SOFT);
        y += 18;
        if (ui.button("clip-make", "Make the clip", Icons.CLAPPERBOARD, 14, y, 160, 34, Ui.Style.ACCENT, true)) film();
        if (ui.button("clip-clear", "Clear", (char) 0, 182, y, 134, 34, Ui.Style.PLAIN, true)) {
            clipFrom = -1;
            ui.closePopup();
        }
    }

    private Filming.Plan plan() {
        return new Filming.Plan(clipFrom, clipTo, PACES[pace], shape);
    }

    private void shown(Ui ui) {
        replay.gui = shown(ui, "replay-gui", "Scoreboard, titles and chat", replay.gui, 10);
        ui.enable(replay.gui);
        replay.chat = shown(ui, "replay-chat", "Chat", replay.chat, 42);
        ui.enable(true);
        replay.names = shown(ui, "replay-names", "Names over players", replay.names, 74);
    }

    private static boolean shown(Ui ui, String id, String label, boolean on, float y) {
        ui.c.text(label, 14, y + 16, 13, Theme.TEXT);
        return ui.toggle(id, on, 290 - 14 - Ui.SWITCH_W, y + 6);
    }

    private static final String[][] KEYS = {{"Play or pause", "P"}, {"5 seconds back or on", "\u2190  \u2192"}, {"Slower or faster", "\u2193  \u2191"}, {"One tick back or on", ",  ."},
            {"Mark this moment", "M"}, {"Add a camera point", "C"}, {"Start or end a clip here", "I  O"}, {"Hide or show these controls", "H"}, {"Look round", "Hold the mouse"}, {"See what a player saw", "Click them"},
            {"Go around a player", "Right-click them"}, {"Nearer, or fly faster", "Mouse wheel"}, {"Up and down", "Jump and sneak"}};

    private static void help(Ui ui) {
        for (int i = 0; i < KEYS.length; i++) {
            float y = 20.5f + i * 25;
            ui.c.text(KEYS[i][0], 14, y, 13, Theme.TEXT);
            ui.c.right(KEYS[i][1], 316, y, 13, Weight.MEDIUM, Theme.SOFT);
        }
    }

    // --- What the buttons and keys do ---

    private void play() {
        if (replay.time() >= replay.length) replay.to(0);
        replay.playing = !replay.playing;
    }

    private void moment(int way) {
        int now = replay.time() + LEAD;
        Mark to = null;
        for (Mark mark : replay.replay.info().marks) {
            // Going back again soon after going back means the one before that.
            if (way < 0 ? mark.at() < now - 1500 && (to == null || mark.at() > to.at()) : mark.at() > now + 200 && (to == null || mark.at() < to.at())) to = mark;
        }
        if (to != null) replay.to(to.at() - LEAD);
        else if (way < 0) replay.to(0);
    }

    private void mark() {
        List<Mark> marks = replay.replay.info().marks;
        marks.add(new Mark(replay.time(), "Marked"));
        marks.sort(Comparator.comparingInt(Mark::at));
        replay.changed = true;
    }

    /** The end stays, unless that leaves nothing between them. */
    private void clipFrom(int time) {
        clipFrom = Math.min(time, Math.max(0, replay.length - SHORTEST));
        if (clipTo < clipFrom + SHORTEST) clipTo = Math.min(replay.length, clipFrom + CLIP);
    }

    private void clipTo(int time) {
        clipTo = Math.max(time, Math.min(replay.length, SHORTEST));
        if (clipFrom < 0 || clipFrom > clipTo - SHORTEST) clipFrom = Math.max(0, clipTo - CLIP);
    }

    // --- Making a clip ---

    private void film() {
        ui.closePopup();
        Filming.Plan plan = plan();
        later(() -> {
            try {
                Filming.start(plan, this::filmed);
            } catch (IOException e) {
                Gooseify.LOG.warn("Can't make a clip", e);
                Notices.show(Notices.Kind.BAD, "The clip wasn't made", Filming.why(e));
            }
        });
    }

    /** Over the window, in its own size. The rest of the screen is in the clip's. */
    @Override
    public void filming(Filming filming) {
        Canvas c = ui.c;
        c.begin();
        float scale = scale(), w = 380, h = 78;
        c.push(0, 0, scale, 1);
        float x = (c.width() / scale - w) / 2, y = c.height() / scale - h - EDGE;
        c.rect(x - 1, y - 1, w + 2, h + 2, 13, Theme.HAIRLINE_STRONG);
        c.rect(x, y, w, h, 12, Theme.HUD_PANEL);
        c.text("Making your clip", x + 16, y + 22, 14, Weight.STRONG, Theme.TEXT);
        c.right((int) (filming.done() * 100) + "%", x + w - 16, y + 22, 13, Weight.MEDIUM, Theme.SOFT);
        c.rect(x + 16, y + 38, w - 32, 4, 2, 0xFF3A3A3E);
        c.rect(x + 16, y + 38, Math.max(4, (w - 32) * filming.done()), 4, 2, Theme.accent());
        int left = filming.left();
        String time = filming.taken() == filming.plan.frames() ? "Finishing" : left < 0 ? "Working out how long it takes" : left < 60 ? "About " + left + (left == 1 ? " second left" : " seconds left") : "About " + (left + 59) / 60 + " minutes left";
        c.text(time, x + 16, y + 59, 12, Theme.SOFT);
        c.right("Esc to stop", x + w - 16, y + 59, 12, Weight.MEDIUM, Theme.SOFT);
        c.pop();
        c.end();
    }

    private void filmed(Filming filming, Path clip) {
        if (clip == null) {
            if (!filming.wasCancelled()) Notices.show(Notices.Kind.BAD, "The clip wasn't made", Filming.why(filming.problem()));
            return;
        }
        String size;
        try {
            size = ", " + Replays.size(Files.size(clip));
        } catch (IOException e) {
            size = "";
        }
        ask(new Sheet("Your clip is ready", clip.getFileName() + "\n" + Replays.clock(filming.plan.length()) + size)
                .answer("Show it in its folder", Ui.Style.ACCENT, () -> openFolder(Filming.folder()))
                .answer("Done", Ui.Style.PLAIN, () -> {
                }));
    }

    private void addPoint() {
        CameraPath.put(replay.replay.info().path, lens.point(replay.time()));
        replay.changed = true;
        Notices.show(Icons.ROUTE, Theme.accent(), "Camera point added", "At " + Replays.clock(replay.time()) + (replay.replay.info().path.size() == 1 ? ". Now add one at another time" : ""));
    }

    @Override
    protected void keyPressed(char character, int key) {
        if (Filming.on()) {
            if (key == Keys.ESCAPE) Filming.cancel();
            return;
        }
        // The start and end of a clip can be set from its panel too.
        if (key == Keys.I && !asking()) clipFrom(replay.time());
        else if (key == Keys.O && !asking()) clipTo(replay.time());
        else if (ui.typing() || ui.popupOpen() || asking()) super.keyPressed(character, key);
        else pressed(character, key);
    }

    private void pressed(char character, int key) {
        switch (key) {
            case Keys.ESCAPE -> {
                if (hidden) hidden = false;
                else close();
            }
            case Keys.P -> play();
            case Keys.LEFT -> replay.to(replay.time() - JUMP);
            case Keys.RIGHT -> replay.to(replay.time() + JUMP);
            case Keys.UP -> replay.speed = SPEEDS[Math.min(SPEEDS.length - 1, speed() + 1)];
            case Keys.DOWN -> replay.speed = SPEEDS[Math.max(0, speed() - 1)];
            case Keys.COMMA -> replay.step(-1);
            case Keys.PERIOD -> replay.step(1);
            case Keys.M -> mark();
            case Keys.C -> addPoint();
            case Keys.H -> hidden = !hidden;
            default -> super.keyPressed(character, key);
        }
    }
}
