package dev.gooseify.dev;

import com.google.gson.JsonParser;
import dev.gooseify.client.config.Config;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.hud.Hud;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.hud.Place;
import dev.gooseify.client.hypixel.ApiKeys;
import dev.gooseify.client.hypixel.HypixelMods;
import dev.gooseify.client.mixin.ChatGuiAccessor;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.module.pvp.ChatLines;
import dev.gooseify.client.module.pvp.PvpMods;
import dev.gooseify.client.setting.Choice;
import dev.gooseify.client.setting.Colour;
import dev.gooseify.client.setting.Key;
import dev.gooseify.client.setting.Picks;
import dev.gooseify.client.setting.Setting;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.replay.Filming;
import dev.gooseify.client.ui.GooseScreen;
import dev.gooseify.client.ui.ReplayScreen;
import dev.gooseify.client.ui.HomeScreen;
import dev.gooseify.client.ui.HudEditor;
import dev.gooseify.client.ui.Menu;
import dev.gooseify.client.ui.Notices;
import dev.gooseify.client.ui.OptionsWindow;
import dev.gooseify.client.util.Pointer;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.dev.mixin.MinecraftInvoker;
import dev.gooseify.dev.mixin.ScreenInvoker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sound.instance.SoundInstance;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.game.ChatScreen;
import net.minecraft.client.gui.screen.game.ConfirmChatLinkScreen;
import net.minecraft.client.gui.screen.menu.AchievementsScreen;
import net.minecraft.client.gui.screen.menu.GameMenuScreen;
import net.minecraft.client.gui.screen.menu.StatsScreen;
import net.minecraft.client.gui.screen.menu.TitleScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.ConnectScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.DownloadingTerrainScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.menu.options.ControlsOptionsScreen;
import net.minecraft.client.gui.screen.menu.options.LanguageOptionsScreen;
import net.minecraft.client.gui.screen.menu.options.OptionsScreen;
import net.minecraft.client.gui.screen.menu.options.SoundsScreen;
import net.minecraft.client.gui.screen.menu.options.VideoOptionsScreen;
import net.minecraft.client.gui.screen.menu.resourcepacks.ResourcePacksScreen;
import net.minecraft.client.gui.screen.menu.world.SelectWorldScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.options.KeyBinding;
import net.minecraft.client.options.ServerListEntry;
import net.minecraft.entity.living.ArmorStandEntity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.network.packet.s2c.play.ChatMessageS2CPacket;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.gen.WorldGeneratorType;
import org.lwjgl.BufferUtils;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;
import org.lwjgl.opengl.GL11;

import javax.imageio.ImageIO;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.Deflater;

/**
 * Plays a script, one command a line, so a change can be checked in the real game with nobody at the keyboard.
 * Start it with {@code -Dgooseify.script=file}. Commands are listed in {@link #run}.
 */
public final class Harness {
    private static final Deque<String> SCRIPT = new ArrayDeque<>();
    private static final File OUT = new File(System.getProperty("gooseify.shots", "shots"));
    private static final long DEADLINE = System.nanoTime() + Long.getLong("gooseify.timeout", 120) * 1_000_000_000L;
    private static final List<Thread> WRITERS = new ArrayList<>();
    private static boolean loaded;
    private static int wait;
    /** Frames drawn since the last command, and how many it takes before the next one. */
    private static int drawn, needed;
    /** A key held for so many frames more. */
    private static int tapped, tapFor;
    private static String shot;
    private static Text screenshot;
    private static String fpsLabel;
    private static long fpsFrom;
    private static long fpsUntil;
    private static float spin;
    private static float spinFrom;
    private static long last;
    private static long[] frames = new long[200_000];
    private static int frameCount;
    /** Mouse movement to add the next time the game reads the mouse. */
    public static int turnX, turnY;

    private Harness() {
    }

    public static boolean running() {
        return !SCRIPT.isEmpty();
    }

    public static void tick(Minecraft mc) {
        mc.options.pauseOnUnfocus = false;  // nobody is at the window
        if (!loaded) {
            loaded = true;
            String file = System.getProperty("gooseify.script");
            if (file != null) {
                ReplayScreen.inBackground = true;
            try {
                    for (String line : Files.readAllLines(Path.of(file))) {
                        if (!line.isBlank() && !line.startsWith("#")) SCRIPT.add(line.trim());
                    }
                } catch (Exception e) {
                    throw new IllegalStateException("Can't read the harness script " + file, e);
                }
            }
        }
        if (SCRIPT.isEmpty()) return;
        Busy.tick(mc);
        Duel.tick(mc);
        Bridge.tick(mc);
        if (System.nanoTime() > DEADLINE) {
            say("TIMEOUT at: " + SCRIPT.peek());
            SCRIPT.clear();
            mc.stop();
            return;
        }
        if (wait > 0) {
            // A wait ends after a frame: on a slow machine all its ticks can pass between two, and a screen needs one to take keys.
            if (wait > 1 || drawn >= needed) wait--;
            return;
        }
        if (shot != null || fpsLabel != null) return;
        // Building something takes thousands of commands, so those don't take a tick each.
        String line;
        do {
            line = SCRIPT.peek();
            drawn = 0;
            needed = 1;
            if (run(mc, line.split(" "), line)) SCRIPT.poll();
        } while (line.startsWith("server ") && !SCRIPT.isEmpty());
    }

    private static void realKey(Minecraft mc, int key, int typed) {
        try {
            for (Object[] field : new Object[][]{{"eventKey", key}, {"eventCharacter", typed}, {"eventKeyState", true}, {"eventRepeat", false}}) {
                var f = org.lwjgl.input.Keyboard.class.getDeclaredField((String) field[0]);
                f.setAccessible(true);
                f.set(null, field[1]);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        if (mc.screen == null) KeyBinding.click(key);
        if (mc.screen != null) mc.screen.handleKeyboard();
    }

    /** Returns false to try the same command again next tick. */
    private static boolean run(Minecraft mc, String[] a, String line) {
        switch (a[0]) {
            case "title" -> {
                if (!(mc.screen instanceof TitleScreen || mc.screen instanceof HomeScreen)) return false;
                wait = 20;
            }
            // world [flat, void or natural] [seed]
            case "world" -> {
                String kind = a.length < 2 ? "flat" : a[1];
                long seed = a.length > 2 ? Long.parseLong(a[2]) : 99;
                boolean natural = !kind.equals("flat") && !kind.equals("void");
                WorldSettings settings = new WorldSettings(seed, WorldSettings.GameMode.CREATIVE, false, false,
                        natural ? WorldGeneratorType.DEFAULT : WorldGeneratorType.FLAT).enableCommands();
                if (kind.equals("void")) settings.setGeneratorOptions("3;minecraft:air;1;");
                mc.startGame("harness-" + (natural ? seed : kind), "Harness", settings);
            }
            // server <command>: as the server's own console, so nothing shows in the chat
            case "server" -> {
                String command = line.substring(7);
                mc.getServer().executeTask(() -> {
                    mc.getServer().getCommandHandler().run(mc.getServer(), command);
                });
            }
            // filmed: waits until the clip that's being made is done
            case "filmed" -> {
                if (Filming.on()) return false;
            }
            // resolution <w> <h>: what pictures are drawn at. It can be larger than the window, which then shows a part.
            case "resolution" -> {
                ((MinecraftInvoker) mc).dev$resize(Integer.parseInt(a[1]), Integer.parseInt(a[2]));
                wait = 10;
            }
            // connect <address> [the ping the server list measured]. Only for a test server on this machine.
            case "connect" -> {
                ServerListEntry server = new ServerListEntry("Test", a[1], false);
                if (a.length > 2) server.ping = Long.parseLong(a[2]);
                mc.openScreen(new ConnectScreen(new TitleScreen(), mc, server));
            }
            // lan <port>: lets a second copy of the game on this machine into the world, with any name
            case "lan" -> mc.getServer().executeTask(() -> {
                mc.getServer().setOnlineMode(false);
                try {
                    mc.getServer().getConnection().bind(InetAddress.getLoopbackAddress(), Integer.parseInt(a[1]));
                } catch (IOException e) {
                    say("CHECK FAILED: " + e);
                }
            });
            // As on a computer that never had Gooseify, where a world says which key opens the menu.
            case "newcomer" -> Config.menuHints(1);
            case "inworld" -> {
                if (mc.world == null || mc.player == null) return false;
                if (mc.screen != null) mc.openScreen(null);
                wait = 40;
            }
            case "" -> {
            }
            // What a key or a click changed is drawn in the frame after the one that took it.
            case "wait" -> {
                wait = Integer.parseInt(a[1]);
                needed = 2;
            }
            case "shot" -> shot = a[1];
            // fps <label> <seconds> [degrees to turn each second]
            case "fps" -> {
                fpsLabel = a[1];
                spin = a.length > 3 ? Float.parseFloat(a[3]) : 0;
                fpsFrom = System.nanoTime();
                spinFrom = mc.player == null ? 0 : mc.player.yaw;
                frameCount = 0;
                last = System.nanoTime();
                fpsUntil = last + Long.parseLong(a[2]) * 1_000_000_000L;
            }
            case "hypixel" -> FakeHypixel.start(mc);
            case "crowd" -> FakeHypixel.crowd(mc, Integer.parseInt(a[1]));
            // trace <name>, or end: every frame's camera into <name>.csv, with the pictures. sway <on, off>: the mouse from side to side.
            case "trace" -> {
                if (a[1].equals("end")) Trace.end();
                else Trace.start(a[1]);
            }
            case "sway" -> Trace.sway(a[1].equals("on"));
            // duel <player or off>: fights them. aim <file> <player>, then aim end: how well a replay's camera is aimed at them
            case "duel" -> Duel.start(mc, a[1]);
            case "aim" -> Duel.aim(a[1], a.length > 2 ? a[2] : "");
            // bridging <yaw or off>: builds a bridge backwards. crosshair <file> <player> <x> <y> <z> <dx> <dz> <blocks>, then crosshair end: where theirs is
            case "bridging" -> Bridge.start(mc, a[1]);
            case "crosshair" -> Bridge.watch(a);
            // busy <players>: they run, swing and build around you until you leave
            case "busy" -> Busy.start(mc, Integer.parseInt(a[1]));
            case "unlist" -> FakeHypixel.unlist(mc, a[1]);
            case "hearts" -> FakeHypixel.hearts(mc);
            // health <player> <points>: what the list says after "hearts"
            case "health" -> FakeHypixel.health(mc, a[1], Integer.parseInt(a[2]));
            case "bed-lost" -> FakeHypixel.bedLost(mc);
            // hit: whatever is nearest that can be hurt, as a click on it would
            case "hit" -> {
                LivingEntity nearest = null;
                for (Object each : mc.world.entities) {
                    if (each instanceof LivingEntity living && living != mc.player && !(living instanceof ArmorStandEntity)
                            && (nearest == null || living.squaredDistanceTo(mc.player) < nearest.squaredDistanceTo(mc.player))) nearest = living;
                }
                if (nearest == null) say("CHECK FAILED: nobody to hit");
                else mc.interactionManager.attackEntity(mc.player, nearest);
            }
            // hears <part of a sound's file name>, and silent <the same>: since the last of these two that found it
            case "hears" -> {
                if (Sounds.heard(a[1]) == 0) say("CHECK FAILED: no sound " + a[1] + " in " + Sounds.names());
            }
            case "silent" -> {
                if (Sounds.heard(a[1]) > 0) say("CHECK FAILED: heard " + a[1]);
            }
            // listen <file>, then listen end: every sound from now on, when it was and where from the ears
            case "listen" -> Sounds.listen(a[1], OUT);
            // apps <name ...>: made-up apps that play a tone each, from now on, instead of this computer's own. With none they all stop
            case "apps" -> FakeApps.play(Arrays.copyOfRange(a, 1, a.length));
            // apps-real: that this computer's own are being listened to, on Windows
            case "apps-real" -> FakeApps.real();
            // speaker <file>, then speaker end: how far the other apps' sound is from the replay's time, in every frame
            case "speaker" -> FakeApps.watch(a[1], OUT.toPath());
            // apps-clock: where in the recording this moment is, and where in the second that the made-up apps go by
            case "apps-clock" -> FakeApps.clock();
            // sound-file <name>: a short beep where the player's own sounds go
            case "sound-file" -> Sounds.beep(Config.folder().resolve("sounds").resolve(a[1]));
            // bad-sound <name>: a file there that isn't what its name says, and sound-gone <name>
            case "bad-sound" -> Sounds.broken(Config.folder().resolve("sounds").resolve(a[1]));
            case "sound-gone" -> new File(Config.folder().resolve("sounds").toFile(), a[1]).delete();
            // reload: as after a change of resource packs, which starts the sound system again
            case "reload" -> mc.reloadResources();
            // said <text>: fails unless a message in the chat has it. unsaid <text>: fails if one does.
            case "said", "unsaid" -> {
                String text = line.split(" ", 2)[1];
                boolean found = false;
                for (var message : ((ChatGuiAccessor) mc.gui.getChat()).gooseify$messages()) found |= message.getText().getString().contains(text);
                if (found != a[0].equals("said")) say("CHECK FAILED: the chat " + (found ? "has " : "doesn't have ") + text);
            }
            // profile <save, use, delete or is> <name>, or for <game> [name]
            case "profile" -> {
                switch (a[1]) {
                    case "save" -> Config.saveAs(a[2]);
                    case "use" -> Config.switchTo(a[2]);
                    case "delete" -> Config.delete(a[2]);
                    case "for" -> Config.profileFor(GameMode.valueOf(a[2]), a.length > 3 ? a[3] : null);
                    default -> {
                        if (!Config.profile().equals(a[2])) say("CHECK FAILED: the profile is " + Config.profile() + ", not " + a[2]);
                    }
                }
            }
            // replay <to, speed, play, pause, eyes, around, free, path, fov, point, gui, chat, names, at or players>: see Watching
            case "replay" -> Watching.run(a);
            case "tagkey" -> ApiKeys.set(ApiKeys.Service.URCHIN, a[1]);
            case "apikey" -> ApiKeys.set(ApiKeys.Service.HYPIXEL, a.length > 1 ? a[1] : "");
            case "bedwars" -> FakeHypixel.game(mc);
            // game-time <seconds>: that game that long after the start, with no generator in sight
            case "game-time" -> FakeHypixel.gameTime(mc, Integer.parseInt(a[1]));
            // pregame <map>: the lobby before that game, which is the only place that says which map it is.
            case "pregame" -> FakeHypixel.pregame(mc, line.substring(8));
            case "bridge" -> FakeHypixel.bridge(mc);
            // player <name> <metres ahead> <metres to the side>
            case "player" -> FakeHypixel.player(mc, a[1], Double.parseDouble(a[2]), Double.parseDouble(a[3]));
            // wear <name> <armour colour, as hex> <item in the hand>, pose <name> <yaw> <pitch>
            case "wear" -> FakeHypixel.wear(mc, a[1], Integer.parseInt(a[2], 16), a[3]);
            case "pose" -> FakeHypixel.pose(mc, a[1], Float.parseFloat(a[2]), Float.parseFloat(a[3]));
            // skin <a player's name, or me> <pixels: marks, full or glass> [slim]: a made-up skin with those outer layers
            case "skin" -> FakeHypixel.skin(mc, a[1], a[2], a.length > 3);
            // above-hotbar <text>: as a server writes it there
            case "above-hotbar" -> mc.getNetworkHandler().handleChatMessage(new ChatMessageS2CPacket(new LiteralText(line.substring(13)), (byte) 2));
            case "placing" -> HypixelMods.HEIGHT_LIMIT.placing(mc.world, new net.minecraft.util.math.BlockPos(0, Integer.parseInt(a[1]), 0), net.minecraft.block.Blocks.WOOL);
            case "tab-text" -> {
                mc.gui.getPlayerTabOverlay().setHeader(new LiteralText("\u00a7bYou are playing on \u00a7eTEST.HYPIXEL"));
                mc.gui.getPlayerTabOverlay().setFooter(new LiteralText("\u00a7aRanks, boosters and more\n\u00a7cat the store"));
            }
            // tooltip <lines>: a screen with a description that long. wheel <1 up, -1 down>: as if the mouse was over it.
            case "tooltip" -> mc.openScreen(new TooltipScreen(Integer.parseInt(a[1])));
            case "wheel" -> {
                PvpMods.TOOLTIPS.scrolled(Integer.parseInt(a[1]));
                wait = 2;
            }
            case "receive" -> FakeHypixel.receive(mc, line.substring(8));
            case "big-title" -> FakeHypixel.bigTitle(mc, line.substring(10));
            case "say" -> mc.player.sendChat(line.substring(4));
            case "chat" -> mc.gui.getChat().addMessage(new LiteralText(line.substring(5).replace('&', '\u00a7')));
            case "look" -> {
                mc.player.yaw = mc.player.lastYaw = Float.parseFloat(a[1]);
                mc.player.pitch = mc.player.lastPitch = Float.parseFloat(a[2]);
            }
            case "key" -> {
                int key = code(a[1]);
                char typed = a[1].length() == 1 ? Character.toLowerCase(a[1].charAt(0)) : 0;
                if (mc.screen != null) ((ScreenInvoker) mc.screen).dev$keyPressed(typed, key);
                else KeyBinding.click(key);
            }
            // hold <key> <on, off or frames>: held for the game's own keys and for ours, which are read straight from the
            // keyboard. For so many frames it's as short a tap on a slow machine as on a fast one.
            case "hold" -> {
                hold(code(a[1]), !a[2].equals("off"));
                if (Character.isDigit(a[2].charAt(0))) {
                    tapped = code(a[1]);
                    tapFor = Integer.parseInt(a[2]);
                }
            }
            // A mouse button in the world: 0 attacks, 1 uses. The game only listens while it has the mouse.
            case "mouse" -> {
                int button = Integer.parseInt(a[1]) - 100;
                mc.focused = true;
                KeyBinding.set(button, a[2].equals("on"));
                if (a[2].equals("on")) KeyBinding.click(button);
            }
            case "turn" -> {
                turnX = Integer.parseInt(a[1]);
                turnY = Integer.parseInt(a[2]);
                mc.focused = true;
            }
            // The chat line at a place in the window, in pixels from the bottom left.
            case "chat-line" -> {
                var chatLine = ((ChatLines) mc.gui.getChat()).gooseify$lineAt(Integer.parseInt(a[1]), Integer.parseInt(a[2]));
                say("CHAT LINE " + (chatLine == null ? null : PvpMods.CHAT.textOf(chatLine)));
            }
            case "open-chat" -> mc.openScreen(new ChatScreen());
            // The screen between two worlds of one server.
            case "loading" -> mc.openScreen(new DownloadingTerrainScreen(mc.player.networkHandler));
            // screenshot, then screenshot-click <word> for a word in the line it gave
            case "screenshot" -> {
                long from = System.nanoTime();
                screenshot = Screenshot.take(mc.gameDir, mc.width, mc.height, mc.getRenderTarget());
                say(String.format("SCREENSHOT in %.1f ms: %s", (System.nanoTime() - from) / 1e6, screenshot.getString()));
                mc.gui.getChat().addMessage(screenshot);
            }
            case "screenshot-click" -> {
                Screen chat = mc.screen == null ? new ChatScreen() : mc.screen;
                boolean found = false;
                for (Text part : screenshot) if (part.getContent().equals(a[1])) found = ((ScreenInvoker) chat).dev$handleClickEvent(part);
                if (!found) say("CHECK FAILED nothing to click called " + a[1]);
            }
            case "screenshots" -> {
                String[] files = new File(mc.gameDir, "screenshots").list();
                say("SCREENSHOTS " + (files == null ? 0 : files.length));
            }
            // leave [slowly]: slowly, a world's own server has begun to stop before the game asks it to
            case "leave" -> {
                mc.world.disconnect();
                if (a.length > 1) java.util.concurrent.locks.LockSupport.parkNanos(48_000_000);
                mc.setWorld(null);
                mc.openScreen(new TitleScreen());
            }
            case "resize" -> mc.gui.getChat().reset();
            // cap <fps>
            case "cap" -> {
                mc.options.fpsLimit = Integer.parseInt(a[1]);
                mc.options.vsync = false;
                Display.setVSyncEnabled(false);
            }
            // Without this the frame rate is the screen's, and two runs can't be told apart.
            case "uncap" -> {
                mc.options.fpsLimit = 100_000;
                mc.options.vsync = false;
                Display.setVSyncEnabled(false);
            }
            // What the server calls itself, which is one of the ways to tell it's Hypixel.
            case "brand" -> mc.player.setServerBrand(line.substring(6));
            case "perspective" -> {
                mc.options.perspective = Integer.parseInt(a[1]);
                wait = 2;
            }
            case "slot" -> mc.player.inventory.selectedSlot = Integer.parseInt(a[1]);
            case "state" -> say(String.format("STATE sprint=%b sneak=%b yaw=%.1f pitch=%.1f x=%.2f z=%.2f perspective=%d focused=%b active=%b screen=%s slot=%d",
                    mc.player.isSprinting(), mc.player.isSneaking(), mc.player.yaw, mc.player.pitch, mc.player.x, mc.player.z, mc.options.perspective,
                    mc.focused, Display.isActive(), mc.screen, mc.player.inventory.selectedSlot));
            // screen <class name, or none>: fails the playtest if something else is open
            case "screen" -> {
                String open = mc.screen == null ? "none" : mc.screen.getClass().getSimpleName();
                if (!open.equals(a[1])) say("CHECK FAILED: the screen is " + open + ", not " + a[1]);
            }
            // real-key <key>: through the keyboard's own event, handled in the order Minecraft.tick does it
            case "real-key" -> realKey(mc, code(a[1]), a[1].length() == 1 ? Character.toLowerCase(a[1].charAt(0)) : 0);
            case "click" -> {
                int x = Integer.parseInt(a[1]), y = Integer.parseInt(a[2]);
                ((ScreenInvoker) mc.screen).dev$mouseClicked(x, y, 0);
                ((ScreenInvoker) mc.screen).dev$mouseReleased(x, y, 0);
            }
            // button <label>: a button of Minecraft's own screens
            case "button" -> {
                ButtonWidget found = null;
                for (ButtonWidget each : ((ScreenInvoker) mc.screen).dev$buttons()) if (each.message.startsWith(line.substring(7))) found = each;
                if (found == null) say("CHECK FAILED: no button " + line.substring(7) + " on " + mc.screen);
                else ((ScreenInvoker) mc.screen).dev$mouseClicked(found.x + 1, found.y + 1, 0);
                wait = 8;
            }
            // tap [+pixels to the right] <what it says>: presses something on our own screens. sees <text>, and lacks <text>.
            case "tap" -> {
                boolean beside = a[1].startsWith("+");
                String label = line.substring(4 + (beside ? a[1].length() + 1 : 0));
                float[] at = Labels.find(label);
                if (at == null) {
                    say("CHECK FAILED: nothing on " + mc.screen + " says " + label);
                    return true;
                }
                if (beside) at[0] += Integer.parseInt(a[1].substring(1));
                SCRIPT.poll();
                for (String next : List.of("release", "wait 1", "press " + at[0] + " " + at[1], "wait 2", "point " + at[0] + " " + at[1], "")) SCRIPT.addFirst(next);
            }
            // carry <what it says> to <what it says>: takes one thing on our own screens to where another is. Then release it.
            case "carry" -> {
                String[] labels = line.substring(6).split(" to ");
                float[] from = Labels.find(labels[0]), to = Labels.find(labels[1]);
                if (from == null || to == null) {
                    say("CHECK FAILED: can't carry " + line.substring(6) + " on " + mc.screen);
                    return true;
                }
                SCRIPT.poll();
                String half = (from[0] + to[0]) / 2 + " " + (from[1] + to[1]) / 2;
                for (String next : List.of("wait 8", "drag " + to[0] + " " + to[1], "wait 1", "drag " + half, "press " + from[0] + " " + from[1], "wait 2", "point " + from[0] + " " + from[1], "")) SCRIPT.addFirst(next);
            }
            // packs make <names>, update <names>, used <names, the one on top first>, or gone. One that starts with New is for a newer Minecraft.
            case "packs" -> Packs.run(mc, a);
            case "sees" -> {
                if (Labels.find(line.substring(5)) == null) say("CHECK FAILED: nothing on " + mc.screen + " says " + line.substring(5));
            }
            case "lacks" -> {
                if (Labels.find(line.substring(6)) != null) say("CHECK FAILED: something on " + mc.screen + " says " + line.substring(6));
            }
            // video <list, change, same, back or fresh>, or video <page>: see VideoCheck. Open the screen first.
            case "video" -> {
                if (!(mc.screen instanceof OptionsWindow window) || window.videoSettings() == null) say("CHECK FAILED: our video settings aren't open, but " + mc.screen);
                else if (!VideoCheck.run(mc, window.videoSettings(), a[1])) window.showVideo(line.substring(6));
                wait = 8;
            }
            case "menu" -> {
                Menu.open();
                if (a.length > 1) Menu.select(line.substring(5));
                wait = 8;
            }
            // One module's settings.
            case "settings" -> {
                Menu.openAt(Modules.byId(a[1]), null);
                wait = 8;
            }
            case "vanilla" -> mc.openScreen(switch (a[1]) {
                case "options" -> new OptionsScreen(mc.screen, mc.options);
                case "controls" -> new ControlsOptionsScreen(mc.screen, mc.options);
                case "language" -> new LanguageOptionsScreen(mc.screen, mc.options, mc.getLanguageManager());
                case "packs" -> new ResourcePacksScreen(mc.screen);
                case "achievements" -> new AchievementsScreen(mc.screen, mc.player.getStats());
                case "stats" -> new StatsScreen(mc.screen, mc.player.getStats());
                case "video" -> new VideoOptionsScreen(mc.screen, mc.options);
                case "sounds" -> new SoundsScreen(mc.screen, mc.options);
                case "servers" -> new MultiplayerScreen(mc.screen);
                case "worlds" -> new SelectWorldScreen(mc.screen);
                case "pause" -> new GameMenuScreen();
                case "link" -> new ConfirmChatLinkScreen((yes, id) -> {
                    say("ANSWER " + yes);
                    mc.openScreen(null);
                }, "https://example.com/geese", 0, false);
                default -> throw new IllegalArgumentException(line);
            });
            case "edit-huds" -> {
                mc.openScreen(new HudEditor(null));
                wait = 4;
            }
            // Our own screens, in pixels from the top left, without touching the real mouse.
            case "point" -> Pointer.test(Float.parseFloat(a[1]), Float.parseFloat(a[2]), false);
            case "press" -> {
                Pointer.test(Float.parseFloat(a[1]), Float.parseFloat(a[2]), true);
                ((ScreenInvoker) mc.screen).dev$mouseClicked(0, 0, 0);
                wait = 1;
            }
            case "drag" -> Pointer.test(Float.parseFloat(a[1]), Float.parseFloat(a[2]), true);
            case "release" -> {
                // The press can have closed it.
                if (mc.screen != null) ((ScreenInvoker) mc.screen).dev$mouseReleased(0, 0, 0);
                Pointer.test(Pointer.x(), Pointer.y(0), false);
                wait = 6;
            }
            case "scroll" -> {
                if (mc.screen instanceof GooseScreen screen) screen.testScroll(Integer.parseInt(a[1]));
                wait = 8;
            }
            case "type" -> {
                if (mc.screen == null) {
                    say("CHECK FAILED: no screen to type into");
                    return true;
                }
                for (char ch : line.substring(5).toCharArray()) ((ScreenInvoker) mc.screen).dev$keyPressed(ch, 0);
                wait = 2;
            }
            // Settings are kept between runs, so start with this for pictures that can be compared.
            case "defaults" -> Modules.all().forEach(Module::resetAll);
            case "all" -> Modules.all().forEach(module -> module.setOn(a[1].equals("on")));
            case "on", "off" -> Modules.byId(a[1]).setOn(a[0].equals("on"));
            case "set" -> {
                for (var setting : (a[1].equals("general") ? Modules.GENERAL : Modules.byId(a[1])).settings()) {
                    if (setting.id.equals(a[2])) setting.load(new JsonParser().parse(line.split(" ", 4)[3]));
                }
            }
            // Where every HUD that shows something is, in units, and any that overlap.
            case "huds" -> boxes();
            case "gui-scale" -> {
                mc.options.guiScale = Integer.parseInt(a[1]);
                if (mc.screen != null) mc.openScreen(null);
            }
            // place <id> <scale> [column row x y]
            case "place" -> {
                Place place = ((HudModule) Modules.byId(a[1])).place;
                place.scale = Float.parseFloat(a[2]);
                if (a.length > 3) {
                    place.column = Integer.parseInt(a[3]);
                    place.row = Integer.parseInt(a[4]);
                    place.x = Float.parseFloat(a[5]);
                    place.y = Float.parseFloat(a[6]);
                }
            }
            // Only smaller than the game started: a window made larger from here isn't drawn all the way.
            case "size" -> {
                Display.setDisplayMode(new DisplayMode(Integer.parseInt(a[1]), Integer.parseInt(a[2])));
                wait = 10;
            }
            case "notice" -> Notices.show(Notices.Kind.valueOf(a[1]), line.split(" ", 3)[2], "Something to read under it");
            case "close" -> mc.openScreen(null);
            // Puts the text back that was there, so a test leaves the computer's clipboard as it found it.
            case "clipboard" -> {
                String before = Screen.getClipboard();
                Screen.setClipboard("goose \u00e9\u2714");
                String read = Screen.getClipboard();
                say(read.equals("goose \u00e9\u2714") ? "CLIPBOARD works" : "CHECK FAILED clipboard gives \"" + read + "\"");
                Screen.setClipboard(before);
            }
            case "share" -> share();
            // import <json>: as if that profile had been shared as text by beta 8 or older. setting <module> <setting>: says what it's set to.
            case "import" -> {
                Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
                deflater.setInput(line.substring(7).getBytes(StandardCharsets.UTF_8));
                deflater.finish();
                byte[] packed = new byte[4096];
                int length = deflater.deflate(packed);
                String code = "gooseify1:" + Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOf(packed, length));
                say("IMPORT " + Config.importShared(code, "Shared") + " profile=" + Config.profile());
            }
            case "setting" -> say("SETTING " + a[1] + " on=" + Modules.byId(a[1]).isOn() + " " + a[2] + "="
                    + Modules.byId(a[1]).settings().stream().filter(s -> s.id.equals(a[2])).findFirst().orElseThrow().save());
            case "quit" -> {
                for (Thread writer : WRITERS) {
                    try {
                        writer.join();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                say("DONE");
                mc.stop();
            }
            default -> throw new IllegalArgumentException("Unknown harness command: " + line);
        }
        return true;
    }

    /** Changes everything a share code can hold, shares it, imports it as a new profile and compares. Then goes back. */
    private static void share() {
        String before = Config.profile();
        int asItWas = Config.share().length();
        Config.saveAs("Sharing");
        int turn = 0;
        for (Module module : Modules.all()) {
            for (Setting<?> setting : module.settings()) change(setting, ++turn);
            module.setOn(!module.isOn());
            if (module instanceof HudModule hud) hud.place.set(new Place(turn % 3, turn / 3 % 3, turn * 1.25f, turn * -0.5f));
            if (module instanceof HudModule hud && turn % 2 == 0) hud.place.scale = 1.35f;
        }
        List<String> sent = shareable();
        String code = Config.share(), problem = Config.importShared("Here's mine: " + code, "Received"), received = Config.profile();
        List<String> got = shareable();
        say("SHARE " + asItWas + " characters, " + code.length() + " with everything changed");
        if (problem != null || received.equals("Sharing")) say("CHECK FAILED the shared profile wasn't imported: " + problem);
        for (int i = 0; i < sent.size(); i++) if (!sent.get(i).equals(got.get(i))) say("CHECK FAILED shared " + sent.get(i) + " but got " + got.get(i));
        Config.switchTo(before);
        Config.delete("Sharing");
        if (!received.equals(before)) Config.delete(received);
    }

    private static void change(Setting<?> setting, int turn) {
        switch (setting) {
            case Toggle toggle -> toggle.set(!toggle.get());
            case Slider slider -> slider.set(slider.min + slider.step * (1 + turn % 4));
            case Choice<?> choice -> choice.setIndex(choice.get().ordinal() + 1);
            case Key key -> key.set(turn % 2 == 0 ? -98 : turn % 200);
            case Picks picks -> picks.set(picks.options.stream().map(Picks.Option::id).toList().reversed());
            case Colour colour -> {
                colour.setChroma(turn % 2 == 0);
                colour.set(turn * 0x01234567);
            }
            default -> {
                // Text stays with its player.
            }
        }
    }

    private static List<String> shareable() {
        List<String> all = new ArrayList<>();
        for (Module module : Modules.all()) {
            all.add(module.id + " on=" + module.isOn() + (module instanceof HudModule hud ? " place=" + hud.savePlace() : ""));
            for (Setting<?> setting : module.settings()) if (!setting.isPersonal()) all.add(module.id + " " + setting.id + "=" + setting.save());
        }
        return all;
    }

    private static final class TooltipScreen extends Screen {
        private final List<String> text = new ArrayList<>();

        TooltipScreen(int lines) {
            for (int i = 1; i <= lines; i++) text.add(i == 1 ? "\u00a76Heavily Enchanted Sword" : "\u00a77Line " + i + " of the description");
        }

        @Override
        public void render(int mouseX, int mouseY, float tickDelta) {
            renderBackground();
            // As an auction's time left does.
            if (text.size() > 1) text.set(1, "\u00a77Ends in: " + System.currentTimeMillis() / 100 % 1000);
            renderTooltip(text, width / 2 - 80, height / 2);
        }
    }

    /** A key by LWJGL's name, or MOUSE0 and MOUSE1 for the buttons. */
    private static int code(String name) {
        return name.startsWith("MOUSE") ? Integer.parseInt(name.substring(5)) - 100 : Keyboard.getKeyIndex(name);
    }

    private static void boxes() {
        Canvas c = Canvas.get();
        c.begin();
        float scale = Hud.scale(), w = c.width() / scale, h = c.height() / scale;
        c.push(0, 0, scale, 1);
        Map<String, Rectangle2D.Float> boxes = new LinkedHashMap<>();
        for (HudModule hud : Modules.huds()) {
            if (!hud.active() || !hud.layout(c, false)) continue;
            var box = new Rectangle2D.Float(hud.place.left(hud.width(), w), hud.place.top(hud.height(), h), hud.width() * hud.place.scale, hud.height() * hud.place.scale);
            say(String.format("HUD %-14s x=%.0f..%.0f y=%.0f..%.0f (%.0f x %.0f)", hud.id, box.x, box.x + box.width, box.y, box.y + box.height, box.width, box.height));
            boxes.forEach((id, other) -> {
                if (other.intersects(box)) say("HUD OVERLAP " + id + " and " + hud.id);
            });
            boxes.put(hud.id, box);
        }
        c.pop();
        c.end();
    }

    private static void hold(int key, boolean on) {
        KeyBinding.set(key, on);
        Key.test(on ? key : Key.NONE);
    }

    public static void heard(SoundInstance sound) {
        Sounds.heard(sound);
    }

    public static void frame(Minecraft mc) {
        drawn++;
        if (tapFor > 0 && --tapFor == 0) hold(tapped, false);
        Labels.frame();
        Trace.frame(mc);
        Duel.frame(mc);
        Bridge.frame(mc);
        FakeApps.frame();
        long now = System.nanoTime();
        if (fpsLabel != null) {
            // By the clock, so every run sees the same view at the same moment however fast it draws.
            if (spin != 0) mc.player.yaw = mc.player.lastYaw = spinFrom + (now - fpsFrom) / 1e9f * spin;
            if (frameCount < frames.length) frames[frameCount++] = now - last;
            last = now;
            if (now > fpsUntil) {
                long[] sorted = Arrays.copyOf(frames, frameCount);
                Arrays.sort(sorted);
                double total = Arrays.stream(sorted).sum();
                int tail = Math.max(1, frameCount / 100);
                double slow = Arrays.stream(sorted, frameCount - tail, frameCount).sum();
                say(String.format("FPS %s avg=%.0f low1=%.0f p50=%.2fms p99=%.2fms max=%.2fms frames=%d", fpsLabel, frameCount * 1e9 / total, tail * 1e9 / slow,
                        sorted[frameCount / 2] / 1e6, sorted[(int) (frameCount * 0.99)] / 1e6, sorted[frameCount - 1] / 1e6, frameCount));
                fpsLabel = null;
            }
        }
        if (shot != null) {
            save(mc.width, mc.height, shot);
            shot = null;
        }
    }

    private static void save(int w, int h, String name) {
        ByteBuffer pixels = BufferUtils.createByteBuffer(w * h * 4);
        // From the game's own target: Slipstream shows it without ever filling the window's buffer.
        Minecraft.getInstance().getRenderTarget().bindWrite(false);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        Minecraft.getInstance().getRenderTarget().unbindWrite();
        // Writing takes long enough to miss a tick or two, which matters when pictures step through an animation.
        Thread writer = new Thread(() -> write(pixels, w, h, name));
        WRITERS.add(writer);
        writer.start();
    }

    private static void write(ByteBuffer pixels, int w, int h, String name) {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = ((h - 1 - y) * w + x) * 4;
                image.setRGB(x, y, (pixels.get(i) & 255) << 16 | (pixels.get(i + 1) & 255) << 8 | pixels.get(i + 2) & 255);
            }
        }
        try {
            OUT.mkdirs();
            File file = new File(OUT, name + ".png");
            ImageIO.write(image, "png", file);
            say("SHOT " + file.getAbsolutePath() + " " + w + "x" + h);
        } catch (Exception e) {
            say("SHOT FAILED " + e);
        }
    }

    static void say(String text) {
        System.out.println("[harness] " + text);
    }
}
