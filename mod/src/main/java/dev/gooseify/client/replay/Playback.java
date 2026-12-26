package dev.gooseify.client.replay;

import com.mojang.authlib.GameProfile;
import dev.gooseify.client.Gooseify;
import dev.gooseify.client.config.Config;
import dev.gooseify.client.mixin.ChatGuiAccessor;
import dev.gooseify.client.mixin.replay.ClientPlayNetworkHandlerAccessor;
import dev.gooseify.client.mixin.replay.GameGuiAccessor;
import dev.gooseify.client.mixin.replay.PlayerInfoInvoker;
import dev.gooseify.client.mixin.replay.WorldInvoker;
import dev.gooseify.client.module.hud.HudMods;
import dev.gooseify.client.ui.GooseScreen;
import dev.gooseify.client.ui.Notices;
import dev.gooseify.client.ui.ReplayScreen;
import io.netty.channel.local.LocalAddress;
import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.EnderChestBlockEntity;
import net.minecraft.block.state.BlockState;
import net.minecraft.client.ClientPlayerInteractionManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.TickTimer;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.gui.chat.ChatGui;
import net.minecraft.client.gui.ChatMessage;
import net.minecraft.client.entity.living.player.RemoteClientPlayerEntity;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.client.sound.instance.SoundInstance;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.PacketFlow;
import net.minecraft.client.network.handler.ClientPlayPacketHandler;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.AddEntityS2CPacket;
import net.minecraft.network.packet.s2c.play.AddPlayerS2CPacket;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.BlocksUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.ChatMessageS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityDataS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityEquipmentS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityHeadAnglesS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityMoveS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityTeleportS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityVelocityS2CPacket;
import net.minecraft.network.packet.s2c.play.GameEventS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerInfoS2CPacket;
import net.minecraft.network.packet.s2c.play.SignUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.WorldChunkS2CPacket;
import net.minecraft.network.packet.s2c.play.WorldChunksS2CPacket;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.team.AbstractTeam;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.WorldChunkSection;

import java.io.IOException;
import java.net.SocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A replay being watched. It's a real world made by the packets that were recorded, except that time in it goes the way
 * the viewer says, there's no server, and the player at the keys is only the camera.
 */
public final class Playback {
    /** In milliseconds. */
    public static final int TICK = 50;
    /** Ticks played out after a jump, for everything to get to where it was going, and to know where it was before. */
    private static final int SETTLE = Trails.KEPT;
    /** Ticks between two places to go back to, and how long before a moment to start again: a title takes that long to go. */
    private static final int EVERY = 200, BEFORE = 100;
    private static final int CAMERA_ID = -1_000_000;
    private static final Minecraft MC = Minecraft.getInstance();

    private static Playback now;

    /** Somewhere to go back to: everything but the blocks, and how many of their changes there had been. */
    private record Place(int tick, Track.Spot spot, Steps.Mark steps, Glance glance, int changes, int lines, byte[] state, int length) {
    }

    private record Line(int tick, Text text) {
    }

    /** The player's own chat and what they typed, which they have back afterwards. */
    private record Chat(int ticks, List<ChatMessage> messages, List<ChatMessage> lines, List<String> typed) {
        static Chat now() {
            ChatGui chat = MC.gui.getChat();
            var lists = (ChatGuiAccessor) chat;
            return new Chat(MC.gui.getTicks(), List.copyOf(lists.gooseify$messages()), List.copyOf(lists.gooseify$lines()), List.copyOf(chat.getRecentMessages()));
        }

        void again() {
            ChatGui chat = MC.gui.getChat();
            var lists = (ChatGuiAccessor) chat;
            chat.clear();
            lists.gooseify$messages().addAll(messages);
            lists.gooseify$lines().addAll(lines);
            chat.getRecentMessages().addAll(typed);
            // How old a message is comes from this, and the replay has set it to its own time.
            ((GameGuiAccessor) MC.gui).gooseify$ticks(ticks);
        }
    }

    public final Replays.Replay replay;
    public final Lens lens;
    public final int length;
    public boolean playing = true;
    /** What's drawn: names over heads, the chat, and with it the scoreboard, titles and boss bar. */
    public boolean names = Replays.VIEWING.names.on(), chat = Replays.VIEWING.chat.on(), gui = Replays.VIEWING.gui.on();
    public double speed = 1;
    /** Whether there's something to write down about it: a mark, a camera point, the part for a clip. */
    public boolean changed;
    /** How much of the bottom of the window the controls cover, in pixels. */
    public float covered;

    private final ReplayFile file;
    private final Track track;
    /** What the player who recorded did, which has its own pace. */
    private final Steps steps;
    private final GameProfile who;
    private final int id;
    private final ClientPlayNetworkHandler handler;
    private final ClientWorld world;
    private final boolean debug, hidden;
    private final int perspective;
    private final Chat chatBefore = Chat.now();
    /** Whoever recorded it. They see themself as others do. */
    private RemoteClientPlayerEntity self;

    private double time;
    /** Ticks played so far, and whether the record after the last one is still to come. */
    private int done;
    private boolean waiting;
    /** What had come by the last tick and the one before, in milliseconds of the recording. */
    private double until, before;
    /** The last their screen showed, or null in a replay that doesn't say. */
    private Glance glance;
    /** The rest of the file can't be read, so this is as far as it goes. */
    private boolean broken;
    /** Nothing makes a sound or a particle while it jumps. */
    private boolean quiet;
    private final List<Place> places = new ArrayList<>();
    private final List<Line> lines = new ArrayList<>();
    private final Changes changes = new Changes();
    /** Players whose skins are here already, so going back doesn't load them again. */
    private final Map<UUID, PlayerInfo> known = new HashMap<>();
    private final Map<LivingEntity, Float> heads = new HashMap<>();
    private final Trails trails = new Trails();
    private final Pings pings = new Pings();
    private final Noise noise;
    /** What the player's other apps played. */
    final Tapes tapes;
    private final Speaker speaker;
    private long last = System.nanoTime(), lastUpkeep = last;
    private int warnings;

    private Playback(Replays.Replay replay) throws IOException {
        this.replay = replay;
        file = ReplayFile.open(replay.file());
        try {
            track = new Track(file);
            steps = new Steps(file);
            if (!track.next() || track.type() != Packets.START) throw new IOException("It doesn't say how it starts");
            var start = WorldState.Start.read(Packets.wrap(track.bytes(), track.from(), track.size()));
            id = start.id();
            who = start.who();
            handler = new ClientPlayNetworkHandler(MC, null, new Nobody(), MC.getSession().getProfile());
            world = start.world(handler, MC.profiler);
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            file.close();
            throw e instanceof IOException io ? io : new IOException(e);
        }
        length = Math.max(1, file.blocks().getLast().end());
        lens = new Lens(id);
        noise = new Noise(world, lens, steps.told);
        tapes = new Tapes(file, List.copyOf(replay.info().apps), Replays.VIEWING.sound::volume);
        speaker = new Speaker(tapes);
        debug = MC.options.debugEnabled;
        hidden = MC.options.hideGui;
        perspective = MC.options.perspective;
    }

    /** A server that isn't there. */
    private static final class Nobody extends Connection {
        Nobody() {
            super(PacketFlow.CLIENTBOUND);
        }

        @Override
        public void send(Packet packet) {
        }

        @Override
        public void tick() {
        }

        @Override
        public void disconnect(Text reason) {
        }

        @Override
        public boolean isConnected() {
            return true;
        }

        /** Some of the speed mods ask. */
        @Override
        public SocketAddress getAddress() {
            return new LocalAddress("replay");
        }
    }

    /** Keys and clicks do nothing in the world, and nobody knows what anyone's hearts were. The hand is there when looking through someone's eyes. */
    private static final class Hands extends ClientPlayerInteractionManager {
        Hands(ClientPlayNetworkHandler handler) {
            super(MC, handler);
        }

        @Override
        public boolean hidesGui() {
            return now == null || !now.lens.throughEyes();
        }

        @Override
        public boolean hasStatusBars() {
            return false;
        }

        @Override
        public boolean hasXpBar() {
            return false;
        }

        @Override
        public void tick() {
        }
    }

    // --- Opening and closing ---

    public static boolean on() {
        return now != null;
    }

    public static Playback now() {
        return now;
    }

    /** From the menu, outside any world. */
    public static Playback open(Replays.Replay replay) throws IOException {
        Playback opened = new Playback(replay);
        now = opened;
        try {
            opened.enter();
            return opened;
        } catch (RuntimeException | OutOfMemoryError e) {
            close();
            throw new IOException(e);
        }
    }

    private void enter() {
        ((ClientPlayNetworkHandlerAccessor) handler).gooseify$world(world);
        MC.interactionManager = new Hands(handler);
        MC.options.debugEnabled = MC.options.hideGui = false;
        MC.options.perspective = 0;
        MC.gui.getChat().clear();
        // What the player last looked at in a game would keep its outline here.
        MC.crosshairTarget = null;
        MC.targetEntity = null;
        MC.setWorld(world);
        MC.player.setNetworkId(CAMERA_ID);
        MC.player.noClip = true;
        appear();
        play(0);
        place(0);
    }

    /** Writes down what the player changed about the one that's open. */
    public static void save() {
        if (now == null || !now.changed) return;
        now.changed = false;
        Replays.changed(now.replay);
    }

    public static void close() {
        Playback closed = now;
        if (closed == null) return;
        Filming.close();
        closed.speaker.close();
        save();
        now = null;
        MC.options.debugEnabled = closed.debug;
        MC.options.hideGui = closed.hidden;
        MC.options.perspective = closed.perspective;
        closed.chatBefore.again();
        clearTitles();
        MC.setWorld(null);
        try {
            closed.file.close();
        } catch (IOException e) {
            Gooseify.LOG.warn("Can't close {}", closed.replay.file(), e);
        }
    }

    // --- Time ---

    public int time() {
        return (int) time;
    }

    private float partial() {
        return (float) (time % TICK / TICK);
    }

    /** At the start of every frame, in place of the game's own clock. */
    public static void frame(TickTimer timer) {
        long clock = System.nanoTime();
        Playback watching = now;
        watching.trails.present();
        double passed = Math.min((clock - watching.last) / 1e6, 250);
        watching.last = clock;
        timer.ticksThisFrame = 0;
        if (clock - watching.lastUpkeep > TICK * 1_000_000L) {
            watching.lastUpkeep = clock;
            upkeep();
            if (now != watching) return;
        }
        Filming filming = Filming.now();
        if (filming != null) {
            watching.play(Math.min(filming.before(), watching.length));
            watching.place(1f / Filming.RATE);
            timer.partialTick = timer.tickDelta = watching.partial();
            watching.speaker.stop();
            return;
        }
        if (watching.playing) {
            watching.play(Math.min(watching.time + passed * watching.speed, watching.length));
            if (watching.time >= watching.length) watching.playing = false;
        }
        if (watching.playing) watching.speaker.play(watching.time, watching.speed);
        else watching.speaker.stop();
        watching.look(passed / 1000);
        timer.partialTick = timer.tickDelta = watching.partial();
    }

    /** What the game does twenty times a second whatever time it is in the replay. */
    private static void upkeep() {
        Config.tick();
        MC.getSoundManager().tick();
        // Something else in the game may have closed it, and there's nothing to do in a replay without it.
        if (MC.screen == null) MC.openScreen(new ReplayScreen());
        // Ours do this in every frame. The game has some of its own, and does it in ticks there aren't any of now.
        if (!(MC.screen instanceof GooseScreen)) MC.screen.handleInputs();
        if (MC.screen != null) MC.screen.tick();
    }

    private void look(double seconds) {
        if (MC.screen instanceof Viewer viewer) viewer.steer((float) seconds);
        place((float) seconds);
    }

    private void place(float seconds) {
        lens.place(replay.info().path, time, partial(), view(partial()), seconds);
        asTheySawIt();
    }

    /** Where whoever is watched is and looks, this far from a tick to the next, or null if the game knows best. */
    private Sights.View view(float partial) {
        if (lens.target != id) {
            Sights.View said = steps.others.at(lens.target, before + (until - before) * partial);
            return said == null || !steps.aims.isFor(lens.target) ? said : steps.aims.correct(said, partial);
        }
        Steps.Look look = steps.look(done - 1, partial);
        return look == null ? null : new Sights.View(Double.NaN, 0, 0, look.yaw(), look.pitch());
    }

    /** Through someone else's eyes, everything is where it was on their screen. */
    private void asTheySawIt() {
        if (!lens.throughEyes() || lens.target == id) return;
        UUID watched = lens.watched().getUuid();
        float more = (float) (pings.of(watched, ping(watched) > 1) / TICK);
        trails.show(lens.watched(), self, late(watched, true) + more, late(watched, false) + more);
    }

    /** How many ticks later than in the recording they're thought to have seen someone. */
    private float late(UUID watched, boolean seesRecorder) {
        int own = ping(who.getId());
        // Their look is drawn that much further on than what the replay has got to.
        return Trails.late(ping(watched), own <= 1 ? replay.info().ping : own, seesRecorder) - (float) (steps.others.beat() / TICK);
    }

    /** What the server said, or -1. */
    private int ping(UUID player) {
        PlayerInfo listed = handler.getOnlinePlayer(player);
        return listed == null ? -1 : listed.getPing();
    }

    /** On to a time that's no earlier than now, tick by tick. */
    private void play(double to) {
        if (broken) {
            playing = false;
            return;
        }
        time = to;
        while (!broken && done <= (int) (time / TICK)) tick();
    }

    /** One tick on or back, and it stops there. */
    public void step(int ticks) {
        playing = false;
        to(((int) (time / TICK) + ticks) * TICK);
    }

    /** To any time. */
    public void to(double wanted) {
        trails.present();
        double target = Math.clamp(wanted, 0, length);
        int goal = (int) (target / TICK);
        quiet = true;
        try {
            if (goal < done - 1) back(goal);
            while (!broken && done < goal - SETTLE) skip();
            while (!broken && done <= goal) tick();
        } catch (IOException | RuntimeException e) {
            broken(e);
        } finally {
            quiet = false;
        }
        time = broken ? Math.min(target, done * TICK) : target;
        last = System.nanoTime();
    }

    /** One tick of the world, the way the game does it. */
    private void tick() {
        try {
            tickNow();
        } catch (RuntimeException e) {
            // Something recorded can be too odd for the game. It isn't worth a crash.
            broken(e);
        }
    }

    private void tickNow() {
        try {
            records(false);
        } catch (IOException e) {
            broken(e);
        }
        if (self.removed && self.getHealth() > 0) appear();
        if (world.getLightningCooldown() > 0) world.setLightningCooldown(world.getLightningCooldown() - 1);
        float turned = self.headYaw;
        world.tickEntities();
        self.lastHeadYaw = turned;
        self.headYaw = turned + MathHelper.wrapDegrees(self.yaw - turned);
        // The world has just made each head's last way to look the one it has now. So this is a turn that takes a tick.
        heads.forEach((entity, yaw) -> entity.headYaw = entity.lastHeadYaw + MathHelper.wrapDegrees(yaw - entity.lastHeadYaw));
        heads.clear();
        noise.tick();
        trails.add(world.getEntities());
        steps.aims.hits(world, steps.others, trails, pings, before, until, (player, seen) -> late(player.getUuid(), Trails.isRecorder(seen, self)));
        if (lens.throughEyes() && lens.target != id) steps.aims.tick(world, lens.watched(), steps.others, trails, until);
        else steps.aims.clear();
        lens.copy(lens.target == id ? null : view(1), lens.target == id ? glance : null);
        MC.gui.tick();
        HudMods.SCOREBOARD.tick();
        HudMods.BOSS_BAR.tick();
        MC.gameRenderer.tick();
        MC.worldRenderer.tick();
        world.tick();
        if (!quiet) world.doRandomDisplayTicks(MathHelper.floor(lens.x), MathHelper.floor(lens.y), MathHelper.floor(lens.z));
        // The sparks of a hit come off whoever it was, where they're drawn.
        asTheySawIt();
        MC.particleManager.tick();
        trails.present();
        MC.getTextureManager().tick();
        if (Filming.on()) Filming.now().tick();
        after();
    }

    /** One tick nobody sees: only what the server said. */
    private void skip() throws IOException {
        trails.clear();
        noise.clear();
        steps.aims.clear();
        steps.others.clear();
        records(true);
        heads.forEach((entity, yaw) -> entity.headYaw = entity.lastHeadYaw = yaw);
        heads.clear();
        MC.gui.tick();
        if (done % 20 == 0) world.unloadEntities();
        after();
    }

    private void after() {
        if (places.isEmpty() || done - places.getLast().tick >= EVERY) {
            Records state = WorldState.withoutBlocks(handler, world, self, who);
            places.add(new Place(done, spot(), steps.mark(), glance, changes.size(), lines.size(), Arrays.copyOf(state.bytes, state.length), state.length));
        }
        done++;
    }

    /** Applies what had come by the tick that's next. */
    private void records(boolean skipping) throws IOException {
        ((GameGuiAccessor) MC.gui).gooseify$ticks(done);
        steps.to(done);
        before = until;
        until = Math.max(0, done * TICK - steps.shift());
        steps.others.after(before);
        steps.others.tick(before);
        steps.told.after(before);
        steps.aims.after(before);
        noise.begin(self, until, quiet || done == 0);
        List<Steps.Step> theirs = steps.take(done);
        // What had come before their game's tick was in it. For anyone else's eyes the server's own beat matters more.
        double by = theirs.isEmpty() || lens.target != id ? until : Math.clamp(theirs.getLast().time(), until - TICK / 2.0, until + TICK / 2.0);
        // Their own game did it to the world as it was then. If the server disagreed, it said so after that.
        for (Steps.Step step : theirs) {
            for (Steps.Own own : step.own()) {
                said(Math.min(by, own.time()), skipping);
                own(own);
            }
        }
        said(by, skipping);
        for (Steps.Step step : theirs) {
            apply(Packets.SELF, step.body(), 0, step.body().length, skipping);
            if (step.glance() != null) glance = step.glance();
        }
    }

    /** All the server has said by a time. */
    private void said(double by, boolean skipping) throws IOException {
        while (waiting || track.next()) {
            waiting = track.time() > by;
            if (waiting) return;
            if (track.type() < Packets.SELF) apply(track.type(), track.bytes(), track.from(), track.size(), skipping);
        }
    }

    private void own(Steps.Own own) {
        try {
            Packet<ClientPlayPacketHandler> packet = Packets.read(own.type(), Packets.wrap(own.body(), 0, own.body().length));
            if (packet != null) packet.handle(handler);
        } catch (IOException | RuntimeException e) {
            warn(own.type(), e);
        }
    }

    // --- Going back ---

    /** Where the record it's waiting to apply begins, or the next one does. */
    private Track.Spot spot() {
        return waiting ? track.before() : track.spot();
    }

    private void back(int goal) throws IOException {
        int which = places.size() - 1;
        while (which > 0 && places.get(which).tick > goal - BEFORE) which--;
        Place place = places.get(which);
        places.subList(which + 1, places.size()).clear();
        changes.undo(place.changes);
        lines.subList(place.lines, lines.size()).clear();
        empty();
        var state = new Records.Reader(place.state, place.length);
        while (state.next()) apply(state.type, state.bytes, state.from, state.size, true);
        for (Line line : lines) {
            if (line.tick < place.tick - 200) continue;
            ((GameGuiAccessor) MC.gui).gooseify$ticks(line.tick);
            MC.gui.getChat().addMessage(line.text);
        }
        track.to(place.spot);
        steps.back(place.steps);
        glance = place.glance;
        waiting = broken = false;
        // That tick again, but nothing the server said is left of it. Until then nobody has a place they came from.
        done = place.tick;
        until = Math.max(0, done * TICK - steps.shift());
    }

    /** Takes away everything but the blocks. */
    private void empty() {
        noise.clear();
        for (Entity entity : List.copyOf(world.getEntities())) {
            if (entity == MC.player) continue;
            world.updateBlockMiningProgress(entity.getNetworkId(), BlockPos.ORIGIN, -1);
            world.removeEntity(entity.getNetworkId());
            entity.removed = true;
        }
        world.unloadEntities();
        world.globalEntities.clear();
        heads.clear();
        trails.clear();
        steps.aims.clear();
        steps.others.clear();
        // Nobody says who has a chest open. One that stayed open wouldn't make a sound when it's opened again.
        for (BlockEntity block : world.blockEntities) {
            if (block instanceof ChestBlockEntity chest) {
                chest.viewerCount = 0;
                chest.animationProgress = chest.lastAnimationProgress = 0;
            } else if (block instanceof EnderChestBlockEntity chest) {
                chest.viewerCount = 0;
                chest.animationProgress = chest.lastAnimationProgress = 0;
            }
        }
        ((WorldInvoker) world).gooseify$scoreboard(new Scoreboard());
        ((ClientPlayNetworkHandlerAccessor) handler).gooseify$onlinePlayers().clear();
        world.getData().setRaining(false);
        world.setRain(0);
        world.setThunder(0);
        MC.particleManager.setWorld(world);
        MC.getSoundManager().stop();
        MC.gui.getChat().clear();
        clearTitles();
        appear();
    }

    private static void clearTitles() {
        MC.gui.setTitles(null, null, -1, -1, -1);
        MC.gui.resetTitleTimes();
        MC.gui.setOverlayMessage("", false);
    }

    /** Puts whoever recorded it into the world, again if they died or left it. */
    private void appear() {
        RemoteClientPlayerEntity old = self;
        self = new RemoteClientPlayerEntity(world, who);
        if (old != null) {
            self.getSyncedData().update(old.getSyncedData().getAll());
            for (int slot = 0; slot < 5; slot++) self.setEquipment(slot, old.getEquipment(slot));
            self.setPositionAndAngles(old.x, old.y, old.z, old.yaw, old.pitch);
        }
        world.forceEntity(id, self);
    }

    /** What blocks were before each change to them, and what was written on them. */
    private final class Changes {
        private long[] places = new long[1024];
        private int[] states = new int[1024];
        private final Map<Integer, BlockEntity> entities = new HashMap<>();
        private final Map<Integer, Packet<ClientPlayPacketHandler>> contents = new HashMap<>();
        private int size;
        private boolean undoing;

        void add(BlockPos pos, BlockState was, BlockEntity entity) {
            if (undoing) return;
            if (size == places.length) {
                places = Arrays.copyOf(places, size * 2);
                states = Arrays.copyOf(states, size * 2);
            }
            if (entity != null) entities.put(size, entity);
            places[size] = pos.toLong();
            states[size++] = Block.serialize(was);
        }

        /** The text of a sign, a head's owner or a banner's pattern is about to change. The block itself stays. */
        @SuppressWarnings("unchecked")
        void written(BlockPos pos) {
            BlockEntity entity = world.getBlockEntity(pos);
            var was = entity == null ? null : (Packet<ClientPlayPacketHandler>) entity.createUpdatePacket();
            if (was == null) return;
            add(pos, world.getBlockState(pos), null);
            contents.put(size - 1, was);
        }

        int size() {
            return size;
        }

        void undo(int to) {
            undoing = true;
            while (size > to) {
                BlockPos pos = BlockPos.fromLong(places[--size]);
                var said = contents.remove(size);
                if (said != null) {
                    said.handle(handler);
                    world.notifyRegionChanged(pos, pos);
                    continue;
                }
                world.setBlockState(pos, Block.deserialize(states[size]), 2);
                BlockEntity entity = entities.remove(size);
                if (entity == null) continue;
                entity.cancelRemoval();
                world.setBlockEntity(pos, entity);
            }
            undoing = false;
        }
    }

    /** A block in the replay has become another. */
    public static void changed(BlockPos pos, BlockState was, BlockEntity entity) {
        now.changes.add(pos, was, entity);
    }

    // --- What the server said ---

    private void apply(int type, byte[] bytes, int from, int size, boolean skipping) {
        try {
            PacketByteBuf body = Packets.wrap(bytes, from, size);
            if (type == Packets.SELF) {
                Self.apply(body, self, skipping || done == 0);
                return;
            }
            Packet<ClientPlayPacketHandler> packet = Packets.read(type, body);
            if (packet != null && !left(packet)) packet.handle(handler);
            if (packet instanceof PlayerInfoS2CPacket list) remember(list);
            // The server takes its own characters off the list of players soon after, and their skins with it.
            else if (packet instanceof AddPlayerS2CPacket player && world.getEntity(player.getId()) instanceof ClientPlayerEntity made) made.hasInfo();
        } catch (IOException | RuntimeException e) {
            warn(type, e);
        }
    }

    private void warn(int type, Exception e) {
        if (warnings++ < 5) Gooseify.LOG.warn("Can't play a record of type {}", type, e);
    }

    /** Takes a packet out of the game's hands: for what it means elsewhere, or what's done another way here. */
    private boolean left(Packet<?> packet) {
        switch (packet) {
            case EntityDataS2CPacket data -> {
                return data.getId() == id;
            }
            case EntityEquipmentS2CPacket item -> {
                return item.getId() == id;
            }
            case EntityVelocityS2CPacket velocity -> {
                return velocity.getId() == id;
            }
            case EntityTeleportS2CPacket teleport -> {
                return teleport.getId() == id;
            }
            case EntityMoveS2CPacket move -> {
                return move.getEntity(world) == self;
            }
            case EntityHeadAnglesS2CPacket head -> {
                if (head.getEntity(world) instanceof LivingEntity living && living != self) heads.put(living, head.getHeadYaw() * 360 / 256f);
                return true;
            }
            // An arrow of theirs that hit. The game would play it at the camera. Then another game mode, the credits, and the demo's messages.
            case GameEventS2CPacket event -> {
                if (event.getEvent() == 6) {
                    world.playSound(self.x, self.y + self.getEyeHeight(), self.z, "random.successful_hit", 0.18f, 0.45f, false);
                    return true;
                }
                return event.getEvent() >= 3 && event.getEvent() <= 5;
            }
            case ChatMessageS2CPacket said -> {
                if (said.getType() != 2) lines.add(new Line(done, said.getMessage()));
                return false;
            }
            case SignUpdateS2CPacket sign -> {
                changes.written(sign.getPos());
                return false;
            }
            case BlockEntityUpdateS2CPacket block -> {
                changes.written(block.getPos());
                return false;
            }
            case BlockUpdateS2CPacket block -> {
                noise.change(block.getPos(), block.getBlockState());
                return false;
            }
            case BlocksUpdateS2CPacket blocks -> {
                for (var block : blocks.getUpdates()) noise.change(block.getBlockPos(), block.getBlockState());
                return false;
            }
            case AddEntityS2CPacket made -> {
                noise.appears(made);
                return false;
            }
            case WorldChunkS2CPacket chunk -> {
                return chunk(chunk.getChunkX(), chunk.getChunkZ(), chunk.getChunkData(), chunk.getSections(), chunk.isFull());
            }
            case WorldChunksS2CPacket chunks -> {
                for (int i = 0; i < chunks.getChunkCount(); i++) {
                    if (chunk(chunks.getChunkX(i), chunks.getChunkZ(i), chunks.getData(i), chunks.getSections(i), true)) continue;
                    world.updateChunk(chunks.getChunkX(i), chunks.getChunkZ(i), true);
                    load(chunks.getChunkX(i), chunks.getChunkZ(i), chunks.getData(i), chunks.getSections(i));
                }
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    private void load(int x, int z, byte[] data, int sections) {
        WorldChunk chunk = world.getChunkAt(x, z);
        chunk.update(data, sections, true);
        world.notifyRegionChanged(x << 4, 0, z << 4, (x << 4) + 15, 256, (z << 4) + 15);
        if (!world.dimension.hasNoSky()) return;
        chunk.resetBorderLightChecks();
    }

    /**
     * True if it's here already. A chunk out of the recorder's sight stays in ours, since the camera can go anywhere, and
     * one that's sent again only changes what is different, so that can be undone like any other change.
     */
    private boolean chunk(int x, int z, byte[] data, int sections, boolean full) {
        if (full && sections == 0) return true;
        if (!((WorldInvoker) world).gooseify$isLoaded(x, z, false)) return false;
        WorldChunk sent = new WorldChunk(world, x, z), here = world.getChunkAt(x, z);
        sent.update(data, sections, full);
        for (int i = 0; i < 16; i++) {
            if (!full && (sections >> i & 1) == 0) continue;
            WorldChunkSection a = here.getSections()[i], b = sent.getSections()[i];
            if (a == null && b == null) continue;
            char[] now = a == null ? new char[4096] : a.getBlockStates().clone(), then = b == null ? new char[4096] : b.getBlockStates();
            for (int k = 0; k < 4096; k++) {
                if (now[k] == then[k]) continue;
                BlockState state = Block.STATE_REGISTRY.get(then[k]);
                if (state != null) world.setBlockState(new BlockPos((x << 4) + (k & 15), (i << 4) + (k >> 8), (z << 4) + (k >> 4 & 15)), state, 2);
            }
        }
        return true;
    }

    /** Keeps one entry for each player, with the skin it has. */
    private void remember(PlayerInfoS2CPacket list) {
        if (list.getAction() != PlayerInfoS2CPacket.Action.ADD_PLAYER) return;
        Map<UUID, PlayerInfo> online = ((ClientPlayNetworkHandlerAccessor) handler).gooseify$onlinePlayers();
        for (PlayerInfoS2CPacket.Entry entry : list.getEntries()) {
            UUID player = entry.getProfile().getId();
            PlayerInfo made = online.get(player), had = known.get(player);
            if (made == null || made == had) continue;
            if (had == null || !had.getProfile().getProperties().equals(made.getProfile().getProperties()) || !had.getProfile().equals(made.getProfile())) {
                known.put(player, made);
                continue;
            }
            var same = (PlayerInfoInvoker) had;
            same.gooseify$gameMode(made.getGameMode());
            same.gooseify$ping(made.getPing());
            had.setDisplayName(made.getDisplayName());
            online.put(player, had);
        }
    }

    private void broken(Exception e) {
        Gooseify.LOG.warn("Can't read more of {}", replay.file(), e);
        playing = false;
        waiting = true;
        broken = true;
        Notices.show(Notices.Kind.BAD, "The replay ends here", "The rest of the file is damaged");
    }

    // --- What the game asks while it's on ---

    /** True while it jumps to another time. */
    public static boolean isQuiet() {
        return now != null && now.quiet;
    }

    /** How loud the player wants the game itself, from 0 to 1. */
    public static float loudness() {
        return now == null ? 1 : (float) Replays.VIEWING.sound.volume(Viewing.GAME);
    }

    /** True if a sound isn't for now: while it jumps, and while there's a clip for it to go into. */
    public static boolean takes(SoundInstance sound, int delay) {
        if (now == null) return false;
        if (!now.quiet && Filming.on()) Filming.now().sound(sound, delay);
        return now.quiet || Filming.on();
    }

    /** Whoever is being looked through is around the camera. So is someone it goes around, once a wall leaves no room behind them. */
    public static boolean hides(Entity entity) {
        return now != null && entity.getNetworkId() == now.lens.target && (now.lens.mode == Lens.Mode.EYES || now.lens.isInside(entity));
    }

    /** The name of whoever recorded it. The sidebar can be another for each team. */
    public static String recordedBy() {
        return now.who.getName();
    }

    /** Whether whoever recorded it couldn't see this player at all. */
    public static boolean isUnseen(PlayerEntity player) {
        if (!player.isInvisible() || player == now.self) return false;
        AbstractTeam team = player.getScoreboardTeam();
        return team == null || now.self.getScoreboardTeam() != team || !team.showFriendlyInvisibles();
    }

    public static boolean hidesNames() {
        return now != null && !now.names;
    }

    public static boolean hidesGui() {
        return now != null && !now.gui;
    }

    public static float covered() {
        return now == null ? 0 : now.covered;
    }

    public static boolean hidesChat() {
        return now != null && !now.chat;
    }

    /** Whose hand it is, or null. */
    public static PlayerInfo hand() {
        return now != null && now.lens.throughEyes() && now.lens.watched() instanceof PlayerEntity player ? now.info(player) : null;
    }

    public PlayerInfo info(PlayerEntity player) {
        PlayerInfo listed = known.get(player.getUuid());
        return listed == null ? handler.getOnlinePlayer(player.getUuid()) : listed;
    }

    public static boolean throughEyes() {
        return now != null && now.lens.throughEyes();
    }

    public static float fov() {
        return now.lens.fov;
    }

    /** Everyone the viewer can watch, whoever recorded it first and then by name. */
    public List<PlayerEntity> players() {
        List<PlayerEntity> players = new ArrayList<>();
        for (Entity entity : world.getEntities()) {
            if (entity instanceof PlayerEntity player && player != MC.player && player != self && !player.isInvisible()
                    && handler.getOnlinePlayer(player.getUuid()) != null) players.add(player);
        }
        players.sort(Comparator.comparing(PlayerEntity::getName, String.CASE_INSENSITIVE_ORDER));
        players.addFirst(self);
        return players;
    }

    public int recorder() {
        return id;
    }
}
