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
import dev.gooseify.client.replay.ReplayInfo.App;
import dev.gooseify.client.replay.ReplayInfo.Mark;
import dev.gooseify.client.replay.ReplayMod;
import dev.gooseify.client.replay.Replays;
import dev.gooseify.client.replay.Viewer;
import dev.gooseify.client.replay.Viewing;
import dev.gooseify.client.setting.Key;
import dev.gooseify.client.setting.Levels;
import dev.gooseify.client.util.Keys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.client.options.KeyBinding;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.Display;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Watching a replay. The mouse turns the camera as it does in the game, and the controls are folded away to a line along
 * the bottom. Escape gives the mouse back and brings them up, a click on the world goes back to looking around.
 */
public final class ReplayScreen extends GooseScreen implements Viewer {
    private static final ReplayMod KEYS = Replays.MOD;
    private static final Viewing KEPT = Replays.VIEWING;
    private static final double[] SPEEDS = {0.1, 0.25, 0.5, 1, 2, 4, 8};
    private static final float BAR = 56, EDGE = 14, PAD = 12;
    private static final int JUMP = 5000;
    /** How long a movement key is held to leave someone's eyes, in seconds. Shorter is a slip of the finger. */
    private static final float HOLD = 0.35f;
    /** The first time there's more to say about how it works, for a while. */
    private static boolean told;
    /** For the test harness, whose window is behind all others. */
    public static boolean inBackground;

    private final Playback replay = Playback.now();
    private final Lens lens = replay.lens;
    private final ReplayTimeline timeline = new ReplayTimeline(this);
    private boolean hidden;
    /** Whether the mouse turns the camera. If not, it's a pointer for the controls. */
    private boolean looking;
    private float heldFor;
    /** What it was looking at before, and whether the movement key held since then has to be let go first. */
    private Lens.Mode was;
    private int whom;
    private boolean letGo;
    /** How far the wheel was turned back through someone's eyes, and when. */
    private float back;
    private long turned;
    /** A few words over the world, and until when. */
    private String said = "";
    private long saidUntil;
    /** A popup that another one asked for. */
    private String next = "";
    private String watching = "";
    private static final double[] PACES = {0.25, 0.5, 1, 2};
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

    @Override
    public void init() {
        super.init();
        // In another window the mouse has to work.
        if (!looking && age() < 1 && inFront()) look(true);
    }

    @Override
    public void removed() {
        look(false);
        super.removed();
    }

    // --- The camera ---

    /** Takes the mouse to look around with, or gives it back. */
    private void look(boolean on) {
        if (on == looking) return;
        looking = on;
        heldFor = 0;
        if (on) {
            ui.closePopup();
            ui.letGo();
            timeline.letGo();
            minecraft.mouse.lock();
            // How far it went before this isn't a turn.
            minecraft.mouse.tick();
            say("Esc for the controls", 3);
        } else minecraft.mouse.unlock();
    }

    private static boolean inFront() {
        return Display.isActive() || inBackground;
    }

    @Override
    public void steer(float seconds) {
        if (looking && !inFront()) look(false);
        if (looking) turn();
        if (asking() || ui.typing()) return;
        var options = minecraft.options;
        int forward = held(options.forwardKey) - held(options.backKey), side = held(options.rightKey) - held(options.leftKey),
                up = held(options.jumpKey) - held(options.sneakKey);
        boolean any = (forward | side | up) != 0;
        if (lens.mode != was || lens.target != whom) {
            was = lens.mode;
            whom = lens.target;
            heldFor = 0;
            // The one they flew here with isn't one to leave with.
            letGo = true;
        }
        letGo &= any;
        if (any && lens.mode != Lens.Mode.FREE) {
            if (letGo) return;
            if (heldFor == 0) say("Hold it to fly off", 1.5f);
            // Not all of a slow frame: a tap while the game hangs for a moment isn't a long hold.
            heldFor += Math.min(seconds, 0.1f);
            if (heldFor < HOLD) return;
            lens.free();
            said = "";
        }
        if (any) told = true;
        else heldFor = 0;
        lens.fly(forward, side, up, seconds);
    }

    /** As the game does it for the same distance. */
    private void turn() {
        var mouse = minecraft.mouse;
        mouse.tick();
        float slow = minecraft.options.mouseSensitivity * 0.6f + 0.2f, turn = slow * slow * slow * 8 * 0.15f;
        lens.turn(mouse.x * turn, mouse.y * (minecraft.options.invertMouseY ? turn : -turn));
    }

    private static int held(KeyBinding key) {
        return Key.down(key.getKeyCode()) ? 1 : 0;
    }

    private void watch(LivingEntity who, Lens.Mode how) {
        lens.watch(who, how);
        told = true;
        String name = who.getDisplayName().getFormattedString();
        say(how == Lens.Mode.EYES ? "What " + name + "\u00a7r saw" : "Around " + name, 1.5f);
    }

    /** A touchpad turns it by parts of a notch, and in many goes. */
    private void wheel(float notches) {
        if (notches == 0) return;
        LivingEntity watched = lens.watched();
        if (lens.mode == Lens.Mode.EYES && watched != null) {
            // Back out of their head, but not for a touch.
            long now = System.nanoTime();
            back = notches > 0 || now - turned > 400_000_000L ? Math.min(0, notches) : back + notches;
            turned = now;
            if (back > -0.99f) return;
            back = 0;
            watch(watched, Lens.Mode.AROUND);
            return;
        }
        float speed = lens.speed;
        lens.wheel(notches);
        if (lens.speed == speed) return;
        KEPT.speed.set((double) lens.speed);
        say("Flying speed " + Math.round(lens.speed), 1);
    }

    /** While the mouse turns the camera: what's in the middle can be clicked. Not with a button that was for something else. */
    private void around(Ui ui, float width, float height, boolean used) {
        wheel(ui.wheel() / 120f);
        LivingEntity under = lens.under(0, 0);
        if (!used && ui.pressedAnywhere()) {
            LivingEntity who = under == null && lens.mode == Lens.Mode.AROUND ? lens.watched() : under;
            if (who != null) watch(who, Lens.Mode.EYES);
        } else if (!used && ui.pressedAnywhere(1)) {
            LivingEntity who = under == null && lens.mode == Lens.Mode.EYES ? lens.watched() : under;
            if (who != null) watch(who, Lens.Mode.AROUND);
        }
        if (hidden || lens.mode != Lens.Mode.FREE) return;
        Canvas c = ui.c;
        float x = width / 2, y = height / 2;
        c.rect(x - 5.5f, y - 1, 11, 2, 1, 0xB3FFFFFF);
        c.rect(x - 1, y - 5.5f, 2, 11, 1, 0xB3FFFFFF);
        if (under != null) pill(c, under.getDisplayName().getFormattedString(), x, y + 28, 1);
    }

    /** While it's a pointer: a click on the world looks around again, and one on somebody is for them. */
    private void behind(Ui ui, float width, float height) {
        if (!ui.hit(0, 0, width, height)) return;
        wheel(ui.wheel() / 120f);
        LivingEntity under = under(width, height);
        if (under != null) ui.tip("replay-under+" + under.getNetworkId(), "See what " + under.getDisplayName().getFormattedString() + "\u00a7r saw");
        boolean right = ui.rightClicked(0, 0, width, height);
        if (!right && !ui.clicked(0, 0, width, height)) return;
        look(true);
        if (under != null) watch(under, right ? Lens.Mode.AROUND : Lens.Mode.EYES);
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
        if (asking()) look(false);
        boolean used = false;
        for (int button = 0; button < 8; button++) used |= (looking || button > 1) && ui.pressedAnywhere(button) && act(button - 100, false);
        // Folds down out of the screen, and comes up from there.
        float gone = ui.ease("replay-fold", looking ? 1 : 0, 180), tall = BAR + EDGE;
        replay.covered = hidden ? 0 : tall * (1 - gone) * ui.c.scale();
        if (timeline.hasClip() && shape == Filming.Shape.TALL && !hidden) sides(ui.c, width, height);
        if (hidden) {
            if (looking) around(ui, width, height, used);
            else behind(ui, width, height);
            return;
        }
        float barY = height - tall * (1 - gone);
        if (gone < 0.99f) {
            // First, so a press on the bar isn't one on the world behind it.
            if (looking) ui.cover(true);
            bar(ui, EDGE, barY, width - EDGE * 2);
            ui.cover(asking());
        }
        if (gone > 0.01f) ReplayTimeline.folded(ui.c, replay, width, height, gone);
        if (looking) around(ui, width, height, used);
        else if (!ui.hit(EDGE, barY, width - EDGE * 2, BAR)) behind(ui, width, height);
        float left = (saidUntil - System.nanoTime()) / 1e9f;
        if (looking && left > 0 && !said.isEmpty()) pill(ui.c, said, width / 2, height - 38, Math.min(1, left * 5));
        told |= age() > 12;
        if (!told && looking) pill(ui.c, lens.mode == Lens.Mode.FREE ? "Fly with your movement keys. Click a player to see what they saw" : "Hold a movement key to fly off. Click a player to see what they saw, right-click to go around them", width / 2, EDGE + 15, 1);
    }

    /** For a moment, while the controls that would show it are folded away. */
    private void say(String what, float seconds) {
        said = what;
        saidUntil = System.nanoTime() + (long) (seconds * 1e9);
    }

    private static void pill(Canvas c, String text, float x, float y, float alpha) {
        float w = c.width(text, 13, Weight.MEDIUM) + 24;
        c.push(0, 0, 1, alpha);
        c.rect(x - w / 2, y - 14, w, 28, 8, Theme.HUD_PANEL);
        c.centred(text, x, y, 13, Weight.MEDIUM, Theme.TEXT);
        c.pop();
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
        float mid = y + BAR / 2, from = camera(ui, x + PAD, mid) + 10, to = right(ui, x + w - PAD, mid) - 12;
        if (ui.button("play", "", replay.playing ? Icons.PAUSE : Icons.PLAY, from, mid - 16, 36, 32, Ui.Style.ACCENT, true)) play();
        if (ui.hit(from, mid - 16, 36, 32)) ui.tip("play?", ReplayKeys.hint(replay.playing ? "Pause" : "Play", KEYS.play));
        from += 36 + 12;
        String length = Replays.clock(replay.length);
        // As wide as it gets, so the line doesn't move when a digit does.
        float room = c.width(length, 13, Weight.STRONG) + 14;
        c.text(Replays.clock(replay.time()), from, mid, 13, Weight.STRONG, Theme.TEXT);
        c.right(length, to, mid, 13, Weight.MEDIUM, Theme.SOFT);
        timeline.draw(ui, from + room, mid, to - from - room * 2);
    }

    /** What the camera does. Returns where it ends. */
    private float camera(Ui ui, float x, float mid) {
        boolean path = !replay.replay.info().path.isEmpty();
        String[] modes = path ? new String[]{"Eyes", "Around", "Free", "Path"} : new String[]{"Eyes", "Around", "Free"};
        float w = modes.length * 52 + 4;
        int now = lens.mode.ordinal(), next = ui.segments("replay-camera", modes, Math.min(now, modes.length - 1), x, mid - 14, w);
        if (next != now) {
            if (next == Lens.Mode.FREE.ordinal()) lens.free();
            else if (lens.watched() != null && next != Lens.Mode.PATH.ordinal()) lens.watch(lens.watched(), Lens.Mode.values()[next]);
            else lens.mode = Lens.Mode.values()[next];
        }
        x += w + 6;
        LivingEntity watched = lens.watched();
        if (watched != null) watching = watched.getName();
        float who = 48;
        boolean over = ui.hit(x, mid - 14, who, 28);
        ui.c.rect(x, mid - 14, who, 28, 8, Theme.mix(Theme.RAISED, Theme.RAISED_HOVER, ui.ease("replay-who", over || ui.popupOpen("replay-who"))));
        if (watched instanceof PlayerEntity player) face(ui, player, x + 8, mid - 8, 16);
        else ui.c.icon(Icons.USER, x + 16, mid, 15, Theme.MUTED);
        ui.c.icon(Icons.CHEVRON_UP, x + who - 12, mid, 13, Theme.MUTED);
        if (over) ui.tip("replay-who?", watching.isEmpty() ? "Who to watch" : watched == null ? watching + " is out of sight at this moment" : "Watching " + watching);
        if (ui.clicked(x, mid - 14, who, 28)) people(ui, x, mid - 14);
        return x + who;
    }

    private void people(Ui ui, float x, float y) {
        List<PlayerEntity> players = replay.players();
        float row = 30, wide = 210, tall = Math.min(8.5f, players.size()) * row + 8;
        ui.openPopup("replay-who", x, y, wide, 28, wide, tall, () -> {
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

    /** Everything that isn't needed all the time. */
    private void more(Ui ui) {
        Canvas c = ui.c;
        KEPT.gui.set(replay.gui = shown(ui, "replay-gui", "Scoreboard, titles and chat", replay.gui, 10));
        ui.enable(replay.gui);
        KEPT.chat.set(replay.chat = shown(ui, "replay-chat", "Chat", replay.chat, 42));
        ui.enable(true);
        KEPT.names.set(replay.names = shown(ui, "replay-names", "Names over players", replay.names, 74));
        c.hairline(14, 113, MORE_W - 28, Theme.HAIRLINE);
        c.text("Field of view", 14, 136, 13, Theme.TEXT);
        // A camera path has its own at each point.
        ui.enable(lens.mode != Lens.Mode.PATH);
        float at = (lens.fov - 10) / 100, to = ui.slider("replay-fov", at, 130, 122, 110);
        if (to != at) {
            lens.fov = lens.wide = 10 + Math.round(to * 100);
            // The same as in the game goes on being that when it's changed there.
            KEPT.fov.set(lens.wide == Math.round(minecraft.options.fov) ? 0.0 : lens.wide);
        }
        ui.enable(true);
        c.right(Math.round(lens.fov) + "", MORE_W - 14, 136, 13, Weight.MEDIUM, Theme.SOFT);
        c.text("Flying speed", 14, 170, 13, Theme.TEXT);
        // Each step of the slider is so many times faster, not so much faster.
        at = (float) (Math.log(lens.speed) / Math.log(200));
        to = ui.slider("replay-speed", at, 130, 156, 110);
        if (Math.abs(to - at) > 0.001f) KEPT.speed.set((double) (lens.speed = (float) Math.pow(200, to)));
        c.right(Math.round(lens.speed) + "", MORE_W - 14, 170, 13, Weight.MEDIUM, Theme.SOFT);
        c.hairline(14, 195, MORE_W - 28, Theme.HAIRLINE);
        int points = replay.replay.info().path.size();
        c.text("Camera path", 14, 216, 13, Weight.STRONG, Theme.TEXT);
        c.text(points == 0 ? "Points it flies through on its own" : points == 1 ? "1 point. Add one at another time" : points + " points", 14, 234, 12, Theme.SOFT);
        if (ui.button("point-add", "Add a point here", Icons.PLUS, 14, 250, 160, 32, Ui.Style.PLAIN, true)) addPoint();
        if (ui.button("point-clear", "Clear", (char) 0, 182, 250, 104, 32, Ui.Style.PLAIN, points > 0)) {
            replay.replay.info().path.clear();
            replay.changed = true;
            if (lens.mode == Lens.Mode.PATH) lens.free();
        }
        c.hairline(14, 295, MORE_W - 28, Theme.HAIRLINE);
        if (ui.button("replay-keys", "Keys", Icons.KEYBOARD, 14, 308, MORE_W - 28, 32, Ui.Style.PLAIN, true)) next = "replay-keys";
    }

    private static final float MORE_W = 300;

    private static final float SOUND_W = 330, SOUND_ROW = 40;

    /** The game's own sound and that of each app that was recorded with it, each app once. */
    private static List<App> sounds(Playback replay) {
        List<App> all = new ArrayList<>();
        all.add(new App(Viewing.GAME, "Game"));
        for (App app : replay.replay.info().apps) if (all.stream().noneMatch(one -> one.id().equals(app.id()))) all.add(app);
        return all;
    }

    private String soundHint() {
        if (!replay.replay.info().apps.isEmpty()) return !Filming.hearsApps(replay.speed) ? "At this speed you only hear the game" : "";
        return KEYS.recordsApps() ? "No other app is in this replay"
                : KEYS.canRecordApps() ? "Music, Discord and other apps can be in your replays too, each by itself. Switch that on in the settings of Replays" : "";
    }

    private float soundHeight() {
        return Math.min(7.5f, sounds(replay).size()) * SOUND_ROW + 12 + (soundHint().isEmpty() ? 0 : 14 + 16 * ui.wrap(soundHint(), 12, SOUND_W - 28).size());
    }

    private void sound(Ui ui) {
        Canvas c = ui.c;
        List<App> all = sounds(replay);
        float tall = Math.min(7.5f, all.size()) * SOUND_ROW;
        ui.beginScroll("replay-sounds", 0, 6, SOUND_W, tall);
        for (int i = 0; i < all.size(); i++) {
            App app = all.get(i);
            float mid = 6 + (i + 0.5f) * SOUND_ROW;
            Levels.Level level = KEPT.sound.of(app.id());
            c.text(c.fit(app.name(), 112, 13, Weight.MEDIUM), 14, mid, 13, level.on() ? Theme.TEXT : Theme.MUTED);
            float volume = ui.slider("sound-volume+" + app.id(), (float) level.volume(), 136, mid - 14, 120);
            boolean on = ui.toggle("sound-on+" + app.id(), level.on(), SOUND_W - 14 - Ui.SWITCH_W, mid - Ui.SWITCH_H / 2);
            // Whoever moves its slider wants to hear it.
            boolean moved = volume != (float) level.volume();
            if (moved || on != level.on()) KEPT.sound.put(app.id(), new Levels.Level(moved ? volume : level.volume(), on || moved));
        }
        ui.endScroll("replay-sounds", 0, 6, SOUND_W, tall, all.size() * SOUND_ROW);
        String hint = soundHint();
        if (hint.isEmpty()) return;
        c.hairline(14, tall + 8, SOUND_W - 28, Theme.HAIRLINE);
        float y = tall + 24;
        for (String line : ui.wrap(hint, 12, SOUND_W - 28)) {
            c.text(line, 14, y, 12, Theme.SOFT);
            y += 16;
        }
    }

    /** What's heard in the clip, in a few words. */
    private String heard(float room) {
        List<App> all = sounds(replay);
        if (!Filming.hearsApps(PACES[pace])) all = all.subList(0, 1);
        List<String> on = all.stream().filter(app -> KEPT.sound.volume(app.id()) > 0).map(App::name).toList();
        return on.isEmpty() ? "None" : on.size() == all.size() && on.size() > 1 ? "Everything" : ui.c.fit(String.join(", ", on), room, 13, Weight.MEDIUM);
    }

    /** From right to left. Returns where it begins. */
    private float right(Ui ui, float x, float mid) {
        float top = mid - 16;
        x -= 32;
        if (ui.iconButton("replay-leave", Icons.X, "Leave (Esc)", x, top, 32, Theme.SOFT)) close();
        x -= 34;
        if (ui.iconButton("replay-more", Icons.SETTINGS, "What's shown, camera and keys", x, top, 32, Theme.SOFT)) ui.openPopup("replay-more", x, top, 32, 32, MORE_W, 354, () -> more(ui));
        if (next.equals("replay-keys")) ui.openPopup(next, x, top, 32, 32, ReplayKeys.W, ReplayKeys.height(), () -> ReplayKeys.draw(ui));
        x -= 34;
        boolean silent = sounds(replay).stream().allMatch(app -> KEPT.sound.volume(app.id()) <= 0);
        if (ui.iconButton("replay-sound", silent ? Icons.VOLUME_X : Icons.VOLUME_2, "Sound", x, top, 32, Theme.SOFT)) next = "replay-sound";
        if (next.equals("replay-sound")) ui.openPopup(next, x, top, 32, 32, SOUND_W, soundHeight(), () -> sound(ui));
        x -= 34;
        if (ui.iconButton("replay-clip", Icons.SCISSORS, "Make a clip", x, top, 32, timeline.hasClip() ? Theme.accent() : Theme.SOFT)) {
            if (!timeline.hasClip()) timeline.endClip(replay.time());
            next = "replay-clip";
        }
        if (next.equals("replay-clip")) ui.openPopup(next, x, top, 32, 32, 330, 290, () -> clip(ui));
        next = "";
        x -= 76;
        String[] labels = new String[SPEEDS.length];
        for (int i = 0; i < labels.length; i++) labels[i] = label(SPEEDS[i]);
        ui.dropdown("replay-rate", labels, speed(), x, mid - 14, 70, i -> replay.speed = SPEEDS[i]);
        return x;
    }

    /** With the part that's set for it, from where another popup is open. */
    void openClip() {
        next = "replay-clip";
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
        c.right(Replays.clock(timeline.clipFrom()), 200, y, 13, Weight.MEDIUM, Theme.SOFT);
        if (ui.button("clip-from-here", here(KEYS.clipFrom), 214, y - 14, 102, 28, Ui.Style.PLAIN)) timeline.startClip(replay.time());
        y += 36;
        c.text("Ends at", 14, y, 13, Theme.TEXT);
        c.right(Replays.clock(timeline.clipTo()), 200, y, 13, Weight.MEDIUM, Theme.SOFT);
        if (ui.button("clip-to-here", here(KEYS.clipTo), 214, y - 14, 102, 28, Ui.Style.PLAIN)) timeline.endClip(replay.time());
        y += 38;
        c.text("Shape", 14, y, 13, Theme.TEXT);
        shape = Filming.Shape.values()[ui.segments("clip-shape", new String[]{"Wide", "For phones"}, shape.ordinal(), 100, y - 14, 216)];
        y += 38;
        c.text("Speed", 14, y, 13, Theme.TEXT);
        String[] labels = new String[PACES.length];
        for (int i = 0; i < labels.length; i++) labels[i] = label(PACES[i]);
        pace = ui.segments("clip-pace", labels, pace, 100, y - 14, 216);
        y += 38;
        c.text("Sound", 14, y, 13, Theme.TEXT);
        c.text(heard(106), 100, y, 13, Theme.SOFT);
        if (ui.button("clip-sound", "Change", 214, y - 14, 102, 28, Ui.Style.PLAIN)) next = "replay-sound";
        c.hairline(14, y + 26, 302, Theme.HAIRLINE);
        y += 46;
        int seconds = Math.max(1, Math.round(plan().length() / 1000f));
        c.text((seconds == 1 ? "1 second" : seconds < 60 ? seconds + " seconds" : Replays.clock(seconds * 1000)) + " of video, from the camera you have now", 14, y, 12, Theme.SOFT);
        y += 18;
        if (ui.button("clip-make", "Make the clip", Icons.CLAPPERBOARD, 14, y, 160, 34, Ui.Style.ACCENT, true)) film();
        if (ui.button("clip-clear", "Clear", (char) 0, 182, y, 134, 34, Ui.Style.PLAIN, true)) {
            timeline.clearClip();
            ui.closePopup();
        }
    }

    /** Long names of keys don't fit on it. */
    private static String here(Key key) {
        return Key.label(key.get()).length() > 2 ? "Here" : ReplayKeys.hint("Here", key);
    }

    private Filming.Plan plan() {
        return new Filming.Plan(timeline.clipFrom(), timeline.clipTo(), PACES[pace], shape);
    }

    private static boolean shown(Ui ui, String id, String label, boolean on, float y) {
        ui.c.text(label, 14, y + 16, 13, Theme.TEXT);
        return ui.toggle(id, on, MORE_W - 14 - Ui.SWITCH_W, y + 6);
    }

    // --- What the buttons and keys do ---

    private void play() {
        if (replay.time() >= replay.length) replay.to(0);
        replay.playing = !replay.playing;
        say(replay.playing ? "Playing" : "Paused", 1);
    }

    private void moment(int way) {
        int now = replay.time() + ReplayTimeline.LEAD;
        Mark to = null;
        for (Mark mark : replay.replay.info().marks) {
            // Going back again soon after going back means the one before that.
            if (way < 0 ? mark.at() < now - 1500 && (to == null || mark.at() > to.at()) : mark.at() > now + 200 && (to == null || mark.at() < to.at())) to = mark;
        }
        if (to != null) replay.to(to.at() - ReplayTimeline.LEAD);
        else if (way < 0) replay.to(0);
        say(to != null ? to.label() + " at " + Replays.clock(to.at()) : way < 0 ? "The start" : "No more moments after this", 1.5f);
    }

    private void jump(int by) {
        replay.to(replay.time() + by);
        sayWhen();
    }

    private void step(int ticks) {
        replay.step(ticks);
        sayWhen();
    }

    private void sayWhen() {
        say(Replays.clock(replay.time()) + " of " + Replays.clock(replay.length), 1);
    }

    private void faster(int by) {
        replay.speed = SPEEDS[Math.clamp(speed() + by, 0, SPEEDS.length - 1)];
        say(label(replay.speed), 1);
    }

    private void sayClip() {
        say("Clip from " + Replays.clock(timeline.clipFrom()) + " to " + Replays.clock(timeline.clipTo()), 1.5f);
    }

    private void mark() {
        List<Mark> marks = replay.replay.info().marks;
        marks.add(new Mark(replay.time(), "Marked"));
        marks.sort(Comparator.comparingInt(Mark::at));
        replay.changed = true;
        say("Marked at " + Replays.clock(replay.time()), 1.5f);
    }

    // --- Making a clip ---

    void film() {
        ui.closePopup();
        look(false);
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
        if (ui.capturing()) {
            super.keyPressed(character, key);
            return;
        }
        // The way Minecraft counts keys that have no number.
        int code = key == 0 && character > 0 ? character + 256 : key;
        // The start and end of a clip can be set from its panel too.
        boolean clip = KEYS.clipFrom.matches(code) || KEYS.clipTo.matches(code);
        if (asking() || !clip && (ui.typing() || ui.popupOpen()) || !act(code, Keyboard.isRepeatEvent())) {
            if (key != Keys.ESCAPE || asking() || ui.typing() || ui.popupOpen()) super.keyPressed(character, key);
            else if (looking || hidden) {
                hidden = false;
                look(false);
            } else close();
        }
    }

    /** What a key or a mouse button is for. False if it's for nothing here. Held, it only goes on with what can be done many times. */
    private boolean act(int code, boolean again) {
        // It flies already.
        if (code == Key.NONE || ReplayKeys.flies(code)) return false;
        if (KEYS.back.matches(code)) jump(-JUMP);
        else if (KEYS.on.matches(code)) jump(JUMP);
        else if (KEYS.tickBack.matches(code)) step(-1);
        else if (KEYS.tickOn.matches(code)) step(1);
        else if (KEYS.slower.matches(code)) faster(-1);
        else if (KEYS.faster.matches(code)) faster(1);
        else if (again) return false;
        else if (KEYS.play.matches(code)) play();
        else if (KEYS.before.matches(code)) moment(-1);
        else if (KEYS.after.matches(code)) moment(1);
        else if (KEYS.mark.matches(code)) mark();
        else if (KEYS.point.matches(code)) addPoint();
        else if (KEYS.clipFrom.matches(code)) {
            timeline.startClip(replay.time());
            sayClip();
        } else if (KEYS.clipTo.matches(code)) {
            timeline.endClip(replay.time());
            sayClip();
        } else if (KEYS.hide.matches(code)) {
            hidden = !hidden;
            look(true);
        } else return false;
        return true;
    }
}
