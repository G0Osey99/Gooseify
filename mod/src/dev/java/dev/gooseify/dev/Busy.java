package dev.gooseify.dev;

import com.mojang.authlib.GameProfile;
import dev.gooseify.dev.mixin.ConnectionAccessor;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.RemoteClientPlayerEntity;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.AddPlayerS2CPacket;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityAnimationS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityHeadAnglesS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityMoveS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerInfoS2CPacket;
import net.minecraft.util.math.BlockPos;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.Consumer;

/** Players who run in circles, swing and build, sent the way a server sends them, for what a full game does to a replay. */
final class Busy {
    private static final int FIRST = 900_000;
    private static int players, ticks;
    private static double middleX, middleZ;

    private Busy() {
    }

    static void start(Minecraft mc, int count) {
        players = count;
        ticks = 0;
        middleX = mc.player.x;
        middleZ = mc.player.z;
        for (int i = 0; i < count; i++) {
            int id = i;
            String name = "Runner_" + i;
            UUID uuid = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
            send(mc, new PlayerInfoS2CPacket(), out -> {
                out.writeVarInt(0);
                out.writeVarInt(1);
                out.writeUuid(uuid);
                out.writeString(name);
                out.writeVarInt(0);
                out.writeVarInt(0);
                out.writeVarInt(40);
                out.writeBoolean(false);
            });
            var player = new RemoteClientPlayerEntity(mc.world, new GameProfile(uuid, name));
            player.setNetworkId(FIRST + id);
            player.setPosition(x(id, 0) / 32.0, mc.player.y, z(id, 0) / 32.0);
            send(mc, new AddPlayerS2CPacket(player));
        }
    }

    private static double angle(int player, int tick) {
        return player * 0.7 + tick * 5.6 / 20 / radius(player);
    }

    private static double radius(int player) {
        return 5 + player % 12 * 1.5;
    }

    private static int x(int player, int tick) {
        return (int) Math.floor((middleX + Math.cos(angle(player, tick)) * radius(player)) * 32);
    }

    private static int z(int player, int tick) {
        return (int) Math.floor((middleZ + Math.sin(angle(player, tick)) * radius(player)) * 32);
    }

    static void tick(Minecraft mc) {
        if (players == 0) return;
        if (mc.player == null) {
            players = 0;
            return;
        }
        ticks++;
        for (int i = 0; i < players; i++) {
            int id = FIRST + i, dx = x(i, ticks) - x(i, ticks - 1), dz = z(i, ticks) - z(i, ticks - 1);
            int yaw = (int) (angle(i, ticks) * 128 / Math.PI);
            send(mc, new EntityMoveS2CPacket.PositionAndAngles(), out -> {
                out.writeVarInt(id);
                out.writeByte(dx);
                out.writeByte(0);
                out.writeByte(dz);
                out.writeByte(yaw);
                out.writeByte(0);
                out.writeBoolean(true);
            });
            send(mc, new EntityHeadAnglesS2CPacket(), out -> {
                out.writeVarInt(id);
                out.writeByte(yaw);
            });
            if ((ticks + i) % 7 == 0) send(mc, new EntityAnimationS2CPacket(), out -> {
                out.writeVarInt(id);
                out.writeByte(0);
            });
            // A block of wool now and then.
            if ((ticks + i * 3) % 40 == 0) {
                BlockPos at = new BlockPos(x(i, ticks) / 32, (int) mc.player.y + 6, z(i, ticks) / 32);
                int wool = 35 << 4 | i % 16;
                send(mc, new BlockUpdateS2CPacket(), out -> {
                    out.writeBlockPos(at);
                    out.writeVarInt(wool);
                });
            }
        }
    }

    private static void send(Minecraft mc, Packet<?> packet, Consumer<PacketByteBuf> write) {
        PacketByteBuf data = new PacketByteBuf(Unpooled.buffer());
        write.accept(data);
        try {
            packet.read(data);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        send(mc, packet);
    }

    private static void send(Minecraft mc, Packet<?> packet) {
        Channel channel = ((ConnectionAccessor) mc.getNetworkHandler().getConnection()).dev$channel();
        channel.eventLoop().execute(() -> channel.pipeline().fireChannelRead(packet));
    }
}
