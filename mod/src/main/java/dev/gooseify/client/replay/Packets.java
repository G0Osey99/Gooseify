package dev.gooseify.client.replay;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.client.network.handler.ClientPlayPacketHandler;
import net.minecraft.network.NetworkProtocol;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.PacketFlow;

import java.io.IOException;
import java.util.List;

/** The kinds of record in a replay: the server's packets under their own numbers, and what only we know. */
final class Packets {
    /** How the world was joined. The first record of all. */
    static final int START = 100;
    /** What changed about the player who recorded it. The server never tells anyone about themself. */
    static final int SELF = 101;
    /** A packet the player's own game made up: what it did by itself, which a server says later or only to the others. And what their screen showed. Both are about the {@link #SELF} that follows. */
    static final int OWN = 102, GLANCE = 103;

    /** Some sound of another app on the computer: which of those in {@link ReplayInfo}, where it belongs in samples, and the packed sound. */
    static final int APP = 104;

    private static final boolean[] KEPT = new boolean[128];
    /** A block, how far one is mined, and an effect or a sound. */
    private static final List<Integer> OWNED = List.of(0x23, 0x25, 0x28, 0x29);

    static {
        // What can be seen or heard in the world, and nothing about the player's own screens, chests or connection. It
        // counts when watching too, since a replay can come from someone else: nothing in one can open a screen or a link.
        for (int id : new int[]{0x02, 0x03, 0x04, 0x0A, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F, 0x10, 0x11, 0x12, 0x13, 0x14, 0x15, 0x16, 0x17, 0x18, 0x19, 0x1A,
                0x1B, 0x1C, 0x1D, 0x1E, 0x20, 0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27, 0x28, 0x29, 0x2A, 0x2B, 0x2C, 0x33, 0x34, 0x35, 0x38, 0x3B, 0x3C,
                0x3D, 0x3E, 0x44, 0x45, 0x47, 0x49}) KEPT[id] = true;
    }

    private Packets() {
    }

    /** Its number, or -1 if it's none of the ones in a replay. */
    static int id(Packet<?> packet) {
        Integer id = NetworkProtocol.PLAY.getPacketId(PacketFlow.CLIENTBOUND, packet);
        return id != null && KEPT[id] ? id : -1;
    }

    static PacketByteBuf bytes(Packet<?> packet) throws IOException {
        PacketByteBuf bytes = buffer();
        packet.write(bytes);
        return bytes;
    }

    static PacketByteBuf buffer() {
        return new PacketByteBuf(Unpooled.buffer());
    }

    static PacketByteBuf wrap(byte[] bytes, int from, int length) {
        return new PacketByteBuf(Unpooled.wrappedBuffer(bytes, from, length));
    }

    /** What the player's own game does by itself. Anything else has to come as the server's, where more is looked after. */
    static boolean isOwn(int id) {
        return OWNED.contains(id);
    }

    /** Null for one that isn't in replays. */
    @SuppressWarnings("unchecked")
    static Packet<ClientPlayPacketHandler> read(int id, ByteBuf body) throws IOException {
        if (id < 0 || id >= KEPT.length || !KEPT[id]) return null;
        try {
            Packet<ClientPlayPacketHandler> packet = NetworkProtocol.PLAY.createPacket(PacketFlow.CLIENTBOUND, id);
            packet.read(new PacketByteBuf(body));
            return packet;
        } catch (ReflectiveOperationException e) {
            throw new IOException(e);
        }
    }
}
