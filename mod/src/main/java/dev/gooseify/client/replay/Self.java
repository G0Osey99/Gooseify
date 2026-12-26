package dev.gooseify.client.replay;

import net.minecraft.entity.data.SyncedData;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/** What changed about the player who records, from one tick to the next. Nobody else's client is told less than their own. */
final class Self {
    private static final int MOVED = 1, DATA = 2, SWUNG = 4, GROUND = 8, ITEM = 16;
    private static final int SNEAKING = 1 << 1, SPRINTING = 1 << 3, USING = 1 << 4;

    private final ItemStack[] equipment = new ItemStack[5];
    private double x = Double.NaN, y, z;
    private float yaw, pitch;
    private boolean ground;
    private byte[] data = {};

    /** Null if nothing did, unless there has to be one for what belongs to this tick. */
    PacketByteBuf changes(PlayerEntity player, boolean anyway) throws IOException {
        int what = 0;
        PacketByteBuf body = Packets.buffer();
        if (player.x != x || player.y != y || player.z != z || player.yaw != yaw || player.pitch != pitch || player.onGround != ground) {
            what |= MOVED;
            body.writeDouble(x = player.x);
            body.writeDouble(y = player.y);
            body.writeDouble(z = player.z);
            body.writeFloat(yaw = player.yaw);
            body.writeFloat(pitch = player.pitch);
            ground = player.onGround;
        }
        if (ground) what |= GROUND;
        byte[] now = data(player);
        if (!Arrays.equals(now, data)) {
            what |= DATA;
            body.writeBytes(data = now);
        }
        // Minecraft starts a swing at 0, just before this looks.
        if (player.armSwinging && player.armSwingingTicks == 0) what |= SWUNG;
        for (int slot = 0; slot < equipment.length; slot++) {
            ItemStack item = player.getEquipment(slot);
            if (ItemStack.matches(item, equipment[slot])) continue;
            equipment[slot] = item == null ? null : item.copy();
            what |= ITEM << slot;
            body.writeItem(item);
        }
        if ((what & ~GROUND) == 0 && !anyway) return null;
        PacketByteBuf all = Packets.buffer();
        all.writeShort(what);
        all.writeBytes(body);
        return all;
    }

    /** Sneaking, sprinting and using an item come from the player's keys. The server's word for them is a moment behind. */
    private static byte[] data(PlayerEntity player) throws IOException {
        int flags = player.getSyncedData().getByte(0) & ~(SNEAKING | SPRINTING | USING);
        if (player.isSneaking()) flags |= SNEAKING;
        if (player.isSprinting()) flags |= SPRINTING;
        if (player.hasItemInUse()) flags |= USING;
        PacketByteBuf bytes = Packets.buffer();
        bytes.writeByte(flags);
        player.getSyncedData().write(bytes);
        byte[] out = new byte[bytes.readableBytes()];
        bytes.readBytes(out);
        return out;
    }

    /** Where they looked, or null if they didn't move or it makes no sense. */
    static float[] look(byte[] step) {
        ByteBuffer from = ByteBuffer.wrap(step);
        int at = Short.BYTES + 3 * Double.BYTES;
        if (step.length < at + 2 * Float.BYTES || (from.getShort() & MOVED) == 0) return null;
        float yaw = from.getFloat(at), pitch = from.getFloat(at + Float.BYTES);
        return Float.isFinite(yaw) && Float.isFinite(pitch) ? new float[]{yaw, pitch} : null;
    }

    /** At once, if nothing is going to tick them there. */
    static void apply(PacketByteBuf from, PlayerEntity to, boolean atOnce) throws IOException {
        int what = from.readShort();
        if ((what & MOVED) != 0) {
            double x = from.readDouble(), y = from.readDouble(), z = from.readDouble();
            float yaw = from.readFloat(), pitch = from.readFloat();
            if (!Double.isFinite(x + y + z + yaw + pitch)) throw new IllegalArgumentException("They can't be there");
            if (atOnce) {
                to.setPositionAndAngles(x, y, z, yaw, pitch);
                to.lastYaw = to.headYaw = to.lastHeadYaw = yaw;
                to.lastPitch = pitch;
            }
            to.lerpPositionAndAngles(x, y, z, yaw, pitch, 1, true);
        }
        to.onGround = (what & GROUND) != 0;
        if ((what & DATA) != 0) {
            byte flags = from.readByte();
            var entries = SyncedData.read(from);
            if (entries != null) to.getSyncedData().update(entries);
            to.getSyncedData().update(0, flags);
        }
        if ((what & SWUNG) != 0) to.swingArm();
        for (int slot = 0; slot < 5; slot++) if ((what & ITEM << slot) != 0) to.setEquipment(slot, from.readItem());
    }
}
