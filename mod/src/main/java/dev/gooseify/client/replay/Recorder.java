package dev.gooseify.client.replay;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.hypixel.StatsEngine;
import dev.gooseify.client.mixin.replay.ConnectionAccessor;
import dev.gooseify.client.module.hud.PingReading;
import dev.gooseify.client.ui.Notices;
import dev.gooseify.client.util.Server;
import dev.gooseify.core.game.Snapshot;
import dev.gooseify.core.parse.LiveGame;
import dev.gooseify.core.parse.Place;
import dev.gooseify.core.parse.Sidebar;
import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.LoginS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerRespawnS2CPacket;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Records the worlds the player is in, each to a replay of its own. It only listens: nothing is sent to a server, and
 * nothing in the game changes. A server sends everything again with a new world, so that's where a replay starts.
 */
public final class Recorder {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final DateTimeFormatter NAMES = DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss-SSS");
    /** Less than this wasn't a game. */
    private static final int SHORTEST = 30_000;
    /** Someone who leaves the game on for the night. */
    private static final int LONGEST = 3 * 60 * 60 * 1000;

    /** Written before the world that packet makes exists. */
    private static final Map<Packet<?>, Recording> STARTING = Collections.synchronizedMap(new IdentityHashMap<>());
    private static volatile Recording current;
    /** Held while one ends or takes over from another: a new world can come in the middle of the game's own tick. */
    private static final Object TURN = new Object();
    private static volatile boolean automatic, byHand;
    private static int dimension;

    private static final PingReading PING = new PingReading();
    private static Self self = new Self();
    private static Glance.Taker glances = new Glance.Taker();
    /** Whether the player's game did something in this tick, and how deep it is in doing what they clicked. */
    private static boolean did;
    private static int acting;
    private static LiveGame.Tally before;
    private static boolean alive;
    private static int ticks;
    /** Whether the one running has turned out to be of something. */
    private static volatile boolean worthwhile;

    private Recorder() {
    }

    // --- On the network's thread ---

    /** Every packet from the server and its bytes, before the game sees it. */
    public static void received(Packet<?> packet, ByteBuf body) {
        try {
            received(packet, body, true);
        } catch (RuntimeException e) {
            // It would look like a broken connection, and end the game.
            Gooseify.LOG.warn("Left {} out of a replay", packet.getClass().getSimpleName(), e);
        }
    }

    private static void received(Packet<?> packet, ByteBuf body, boolean remote) {
        if (packet instanceof LoginS2CPacket login) newWorld(packet, login.getDimension(), remote);
        else if (packet instanceof PlayerRespawnS2CPacket respawn && respawn.getDimension() != dimension) newWorld(packet, respawn.getDimension(), remote);
        else {
            Recording recording = current;
            int id = recording == null ? -1 : Packets.id(packet);
            if (id >= 0) recording.add(id, body);
        }
    }

    /** The same in singleplayer, where packets are never turned into bytes. */
    public static void received(Packet<?> packet) {
        if (current == null && !(packet instanceof LoginS2CPacket) && !(packet instanceof PlayerRespawnS2CPacket)) return;
        try {
            received(packet, Packets.id(packet) < 0 ? null : Packets.bytes(packet), false);
        } catch (IOException | RuntimeException e) {
            Gooseify.LOG.warn("Left {} out of a replay", packet.getClass().getSimpleName(), e);
        }
    }

    private static void newWorld(Packet<?> packet, int next, boolean remote) {
        dimension = next;
        synchronized (TURN) {
            finish(current);
            if (!byHand && !(automatic && remote)) return;
            Recording recording = create(byHand);
            STARTING.put(packet, recording);
            current = recording;
        }
    }

    // --- On the game's thread ---

    /** The game has just made the world this packet is about. */
    public static void worldMade(Packet<?> packet) {
        Recording recording = STARTING.remove(packet);
        if (recording != null) begin(recording);
    }

    /** A replay isn't worth a crash, or the connection: this one ends here instead. */
    private static void broke(Recording recording, Exception e) {
        Gooseify.LOG.warn("Couldn't record", e);
        recording.failed = true;
    }

    private static Recording create(boolean hand) {
        return new Recording(Replays.folder().resolve(NAMES.format(LocalDateTime.now()) + ReplayFile.EXTENSION), hand);
    }

    private static void begin(Recording recording) {
        try {
            beginNow(recording);
        } catch (RuntimeException e) {
            broke(recording, e);
        }
    }

    private static void beginNow(Recording recording) {
        var handler = MC.getNetworkHandler();
        PlayerInfo listed = handler.getOnlinePlayer(MC.player.getUuid());
        var who = listed == null ? MC.player.getGameProfile() : listed.getProfile();
        self = new Self();
        glances = new Glance.Taker();
        did = false;
        before = null;
        alive = true;
        worthwhile = false;
        recording.info.player = who.getName();
        String address = Server.address();
        recording.info.server = Server.onHypixel() ? "Hypixel" : address == null ? "" : address;
        recording.begin(WorldState.of(handler, MC.world, MC.player, WorldState.Start.of(MC.world, MC.player, MC.interactionManager.getGameMode(), who), self));
    }

    public static void tick() {
        boolean wanted = Replays.MOD.isOn() && Replays.MOD.automatic.on(), now = wanted && !automatic;
        automatic = wanted;
        // Switched on in the middle of a game, by the profile for that game perhaps. There's no new world to wait for.
        if (now && MC.player != null && !MC.getNetworkHandler().getConnection().isLocal()) start(false);
        // Seen here and not when it's switched, because changing profiles switches every mod off for a moment.
        if (!Replays.MOD.isOn() && current != null) stop();
        // In menus too, so what's switched off there is off before the next world.
        Overheard.want(Replays.MOD.apps.on(), Replays.MOD.microphone.on(), Replays.MOD.without.get());
        if (MC.player == null || Playback.on()) return;
        boolean second = ++ticks % 20 == 0;
        // Between games too: Hypixel only says it in a lobby.
        if (second) PING.read(MC);
        Recording recording = current;
        if (recording == null) return;
        if (recording.hasBegun()) follow(recording);
        if (!second) return;
        if (recording.hasBegun()) look(recording);
        if (recording.failed) {
            stop(recording);
            Notices.show(Notices.Kind.BAD, "The replay stopped recording", "Is the disk full?");
        } else if (recording.time() > LONGEST) stop(recording);
    }

    private static void follow(Recording recording) {
        try {
            PacketByteBuf glance = glances.take(MC.player);
            if (glance != null) recording.add(Packets.GLANCE, glance);
            PacketByteBuf changes = self.changes(MC.player, did || glance != null);
            did = false;
            if (changes != null) recording.add(Packets.SELF, changes);
        } catch (IOException | RuntimeException e) {
            broke(recording, e);
        }
        if (alive && MC.player.getHealth() <= 0) mark("You died");
        alive = MC.player.getHealth() > 0;
    }

    /** What is it of? On Hypixel, a lobby is of nothing, and SkyBlock never ends. */
    private static void look(Recording recording) {
        recording.info.ping = PING.figure();
        if (!Server.onHypixel()) {
            worthwhile |= recording.time() > SHORTEST;
            return;
        }
        Sidebar sidebar = StatsEngine.readSidebar();
        boolean known = sidebar.place() == Place.GAME || sidebar.place() == Place.PREGAME;
        String title = StatsEngine.sidebarTitle();
        if (!known && !recording.byHand && (sidebar.serverId().startsWith("L") || title.startsWith("Skyblock"))) {
            finish(recording, false);
        } else if (known) {
            worthwhile |= sidebar.place() == Place.GAME;
            recording.about(sidebar.mode().title(), sidebar.map());
        } else if (!sidebar.serverId().isEmpty()) {
            worthwhile |= recording.time() > SHORTEST;
            recording.about(title, "");
        }
    }

    /** What the stats engine sees of a Bed Wars game every tick, or null outside one. */
    public static void follow(Snapshot now) {
        LiveGame.Tally tally = now == null ? null : now.tally();
        if (tally != null && before != null) {
            if (tally.finals() > before.finals()) mark("Final kill");
            if (tally.kills() > before.kills()) mark("Kill");
            if (tally.beds() > before.beds()) mark("Bed broken");
        }
        before = tally;
    }

    /** False if nothing is being recorded. */
    static boolean mark(String label) {
        Recording recording = current;
        if (recording == null || !recording.hasBegun() || Playback.on()) return false;
        recording.mark(label);
        return true;
    }

    /** What the player's own game did, which a server only tells everybody else, or the player a moment later. */
    public static void own(Packet<?> packet) {
        Recording recording = current;
        if (recording == null || !recording.hasBegun() || Playback.on()) return;
        try {
            PacketByteBuf body = Packets.buffer();
            body.writeByte(Packets.id(packet));
            packet.write(body);
            recording.add(Packets.OWN, body);
            did = true;
        } catch (IOException | RuntimeException e) {
            broke(recording, e);
        }
    }

    /** The game does what the player clicked, or is done with it. */
    public static void acts(boolean begins) {
        acting += begins ? 1 : -1;
    }

    /** A block in the player's own game is another one now. If it's by their hand they see it at once, and the server's word for it comes a whole ping later. */
    public static void changed(World world, BlockPos pos) {
        if (acting > 0 && running()) own(new BlockUpdateS2CPacket(world, pos));
    }

    /** The mouse has turned the player for a frame that's about to be drawn. */
    public static void frame(float partial) {
        if (running() && MC.player != null) glances.frame(partial, MC.player.yaw, MC.player.pitch);
    }

    // --- Starting and stopping ---

    public static boolean running() {
        return current != null;
    }

    /** The one that's running, or null. */
    static Recording current() {
        return current;
    }

    static boolean running(Path file) {
        Recording recording = current;
        return recording != null && recording.path.equals(file);
    }

    /** In milliseconds. */
    static int time() {
        Recording recording = current;
        return recording == null ? 0 : recording.time();
    }

    /** From where the player is now. */
    static void start(boolean hand) {
        if (current != null || MC.world == null || Playback.on()) return;
        byHand = hand;
        Recording recording = create(hand);
        // On the network's thread, so that every packet is either already waiting for the game or yet to come. The world
        // as it is after the first of those is where the others go on from.
        ((ConnectionAccessor) MC.getNetworkHandler().getConnection()).gooseify$channel().eventLoop().execute(() -> {
            synchronized (TURN) {
                if (current != null) return;
                Replays.afterPackets(() -> {
                    if (MC.world != null) begin(recording);
                });
                current = recording;
            }
        });
    }

    public static void stop() {
        stop(current);
    }

    private static void stop(Recording recording) {
        byHand = false;
        finish(recording);
    }

    /** The player has left the server or the world. */
    public static void left() {
        stop();
        STARTING.clear();
    }

    private static void finish(Recording recording) {
        if (recording != null) finish(recording, recording.byHand || worthwhile);
    }

    private static void finish(Recording recording, boolean keep) {
        synchronized (TURN) {
            if (current == recording) current = null;
        }
        recording.end(keep, () -> {
            if (keep) Replays.saved(recording);
        });
    }

    /** The game is closing. */
    public static void close() {
        stop();
        Recording.WORK.shutdown();
        try {
            if (!Recording.WORK.awaitTermination(10, TimeUnit.SECONDS)) Gooseify.LOG.warn("A replay wasn't finished in time");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
