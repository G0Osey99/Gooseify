package dev.gooseify.client.replay;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import dev.gooseify.client.Gooseify;
import dev.gooseify.client.mixin.replay.ClientChunkCacheAccessor;
import dev.gooseify.client.mixin.replay.TrackedEntityInvoker;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.AddPlayerS2CPacket;
import net.minecraft.network.packet.s2c.play.AttachEntityS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityDataS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityEquipmentS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityHeadAnglesS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityTeleportS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityVelocityS2CPacket;
import net.minecraft.network.packet.s2c.play.GameEventS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerInfoS2CPacket;
import net.minecraft.network.packet.s2c.play.ScoreboardDisplayS2CPacket;
import net.minecraft.network.packet.s2c.play.ScoreboardObjectiveS2CPacket;
import net.minecraft.network.packet.s2c.play.ScoreboardScoreS2CPacket;
import net.minecraft.network.packet.s2c.play.TeamS2CPacket;
import net.minecraft.network.packet.s2c.play.WorldBorderS2CPacket;
import net.minecraft.network.packet.s2c.play.WorldChunkS2CPacket;
import net.minecraft.network.packet.s2c.play.WorldTimeS2CPacket;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.ScoreboardScore;
import net.minecraft.scoreboard.team.Team;
import net.minecraft.server.TrackedEntity;
import net.minecraft.world.Difficulty;
import net.minecraft.world.gen.WorldGeneratorType;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.chunk.WorldChunk;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The world as it is now, written as the packets that would make it. So a replay can start anywhere, and go back to there. */
final class WorldState {
    private static final int WHOLE = 0xFFFF;

    /** How to join it, and who recorded it. */
    record Start(int id, int dimension, int difficulty, int mode, boolean hardcore, String generator, GameProfile who) {
        static Start of(ClientWorld world, PlayerEntity self, WorldSettings.GameMode mode, GameProfile who) {
            return new Start(self.getNetworkId(), world.dimension.getId(), world.getDifficulty().getId(), mode.getId(),
                    world.getData().isHardcore(), world.getData().getGeneratorType().getKey(), who);
        }

        ClientWorld world(ClientPlayNetworkHandler handler, net.minecraft.util.profiler.Profiler profiler) {
            WorldGeneratorType type = WorldGeneratorType.byKey(generator);
            var settings = new WorldSettings(0, WorldSettings.GameMode.SPECTATOR, false, hardcore, type == null ? WorldGeneratorType.DEFAULT : type);
            return new ClientWorld(handler, settings, dimension, Difficulty.byId(difficulty), profiler);
        }

        PacketByteBuf write() {
            PacketByteBuf to = Packets.buffer();
            to.writeInt(id);
            to.writeByte(dimension);
            to.writeByte(difficulty);
            to.writeByte(mode);
            to.writeBoolean(hardcore);
            to.writeString(generator);
            to.writeString(who.getId() == null ? "" : who.getId().toString());
            to.writeString(who.getName());
            List<Property> properties = new ArrayList<>(who.getProperties().values());
            to.writeByte(properties.size());
            for (Property property : properties) {
                to.writeString(property.getName());
                to.writeString(property.getValue());
                to.writeString(property.hasSignature() ? property.getSignature() : "");
            }
            return to;
        }

        static Start read(PacketByteBuf from) {
            int id = from.readInt(), dimension = from.readByte(), difficulty = from.readByte(), mode = from.readByte();
            boolean hardcore = from.readBoolean();
            String generator = from.readString(32), uuid = from.readString(64), name = from.readString(64);
            GameProfile who = new GameProfile(uuid.isEmpty() ? UUID.nameUUIDFromBytes(name.getBytes()) : UUID.fromString(uuid), name);
            for (int left = from.readByte(); left > 0; left--) {
                String key = from.readString(64), value = from.readString(32767), signature = from.readString(32767);
                who.getProperties().put(key, signature.isEmpty() ? new Property(key, value) : new Property(key, value, signature));
            }
            return new Start(id, dimension, difficulty, mode, hardcore, generator, who);
        }
    }

    /** Bytes. A world is written in parts of about this size: far away chunks add up to more than can be read back at once. */
    private static final int PART = 8 << 20;

    private Records out = new Records(1 << 16);

    private WorldState() {
    }

    /** Everything there is, to start a replay with, in order. */
    static List<Records> of(ClientPlayNetworkHandler handler, ClientWorld world, PlayerEntity self, Start start, Self changes) {
        WorldState state = new WorldState();
        List<Records> parts = new ArrayList<>();
        state.out.add(0, Packets.START, start.write());
        for (WorldChunk chunk : ((ClientChunkCacheAccessor) world.getChunkSource()).gooseify$chunks()) {
            if (chunk.isEmpty()) continue;
            state.chunk(chunk);
            if (state.out.length < PART) continue;
            parts.add(state.out);
            state.out = new Records(1 << 16);
        }
        state.add(handler, world, self, start.who, changes);
        parts.add(state.out);
        return parts;
    }

    /** Everything but the blocks. */
    static Records withoutBlocks(ClientPlayNetworkHandler handler, ClientWorld world, PlayerEntity self, GameProfile who) {
        WorldState state = new WorldState();
        state.add(handler, world, self, who, new Self());
        return state.out;
    }

    private void add(ClientPlayNetworkHandler handler, ClientWorld world, PlayerEntity self, GameProfile who, Self changes) {
        players(handler, who);
        scoreboard(world.getScoreboard());
        world(world);
        for (Entity entity : world.getEntities()) {
            if (entity != self && entity != Minecraft.getInstance().player && !entity.removed) entity(handler, entity);
        }
        try {
            out.add(0, Packets.SELF, changes.changes(self, false));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        for (Entity entity : world.getEntities()) if (entity.vehicle != null) add(new AttachEntityS2CPacket(0, entity, entity.vehicle));
    }

    private void add(Packet<?> packet) {
        int id = Packets.id(packet);
        if (id < 0) return;
        try {
            out.add(0, id, Packets.bytes(packet));
        } catch (IOException | RuntimeException e) {
            Gooseify.LOG.warn("Left {} out of a replay", packet.getClass().getSimpleName(), e);
        }
    }

    private void players(ClientPlayNetworkHandler handler, GameProfile self) {
        PlayerInfoS2CPacket packet = new PlayerInfoS2CPacket(PlayerInfoS2CPacket.Action.ADD_PLAYER, List.of());
        boolean listed = false;
        for (PlayerInfo player : handler.getOnlinePlayers()) {
            if (player.getProfile().getName() == null || player.getGameMode() == null) continue;
            listed |= player.getProfile().getId().equals(self.getId());
            packet.getEntries().add(packet.new Entry(player.getProfile(), player.getPing(), player.getGameMode(), player.getDisplayName()));
        }
        add(packet);
        if (!listed && self.getId() != null) add(listed(self));
    }

    private static PlayerInfoS2CPacket listed(GameProfile player) {
        PlayerInfoS2CPacket packet = new PlayerInfoS2CPacket(PlayerInfoS2CPacket.Action.ADD_PLAYER, List.of());
        packet.getEntries().add(packet.new Entry(player, 0, WorldSettings.GameMode.SURVIVAL, null));
        return packet;
    }

    private void scoreboard(Scoreboard board) {
        for (ScoreboardObjective objective : board.getObjectives()) add(new ScoreboardObjectiveS2CPacket(objective, 0));
        for (ScoreboardScore score : board.getScores()) add(new ScoreboardScoreS2CPacket(score));
        for (int slot = 0; slot < 19; slot++) {
            ScoreboardObjective shown = board.getDisplayObjective(slot);
            if (shown != null) add(new ScoreboardDisplayS2CPacket(slot, shown));
        }
        // A server can give one a colour there isn't, and there's no making a packet of that.
        for (Team team : board.getTeams()) if (team.getColor() != null) add(new TeamS2CPacket(team, 0));
    }

    private void world(ClientWorld world) {
        add(new WorldBorderS2CPacket(world.getWorldBorder(), WorldBorderS2CPacket.Type.INITIALIZE));
        add(new WorldTimeS2CPacket(world.getTime(), world.getTimeOfDay(), world.getGameRules().getBoolean("doDaylightCycle")));
        if (!world.getData().isRaining()) return;
        add(new GameEventS2CPacket(1, 0));
        add(new GameEventS2CPacket(7, world.getRain(1)));
        add(new GameEventS2CPacket(8, world.getThunder(1)));
    }

    private void chunk(WorldChunk chunk) {
        add(new WorldChunkS2CPacket(chunk, true, WHOLE));
        for (BlockEntity block : chunk.getBlockEntities().values()) {
            Packet<?> packet = block.createUpdatePacket();
            if (packet != null) add(packet);
        }
    }

    private void entity(ClientPlayNetworkHandler handler, Entity entity) {
        int id = entity.getNetworkId();
        if (entity instanceof PlayerEntity player) {
            // A server's own characters are only in the player list for as long as it takes to make them.
            boolean listed = handler.getOnlinePlayer(player.getUuid()) != null;
            PlayerInfoS2CPacket list = listed(player.getGameProfile());
            if (!listed) add(list);
            add(new AddPlayerS2CPacket(player));
            if (!listed) {
                PlayerInfoS2CPacket unlist = new PlayerInfoS2CPacket(PlayerInfoS2CPacket.Action.REMOVE_PLAYER, List.of());
                unlist.getEntries().addAll(list.getEntries());
                add(unlist);
            }
        } else {
            try {
                add(((TrackedEntityInvoker) new TrackedEntity(entity, 0, 0, false)).gooseify$packet());
            } catch (IllegalArgumentException e) {
                return;  // lightning, and whatever else a server never announces like this
            }
        }
        // Where the server last put it. It may still be on its way there, and what comes next counts from there.
        if ((entity.lastKnownX | entity.lastKnownY | entity.lastKnownZ) != 0) {
            add(new EntityTeleportS2CPacket(id, entity.lastKnownX, entity.lastKnownY, entity.lastKnownZ,
                    (byte) (entity.yaw * 256 / 360), (byte) (entity.pitch * 256 / 360), entity.onGround));
        }
        if (entity.getSyncedData() != null) add(new EntityDataS2CPacket(id, entity.getSyncedData(), true));
        add(new EntityVelocityS2CPacket(entity));
        if (!(entity instanceof LivingEntity living)) return;
        add(new EntityHeadAnglesS2CPacket(entity, (byte) (living.getHeadYaw() * 256 / 360)));
        for (int slot = 0; slot < 5; slot++) {
            ItemStack item = living.getEquipment(slot);
            if (item != null) add(new EntityEquipmentS2CPacket(id, slot, item));
        }
    }
}
