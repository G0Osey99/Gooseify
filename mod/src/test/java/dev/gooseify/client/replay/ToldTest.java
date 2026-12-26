package dev.gooseify.client.replay;

import io.netty.buffer.Unpooled;
import net.minecraft.network.PacketByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToldTest {
    private final Told told = new Told();

    private void sound(int type, int time, String name, double x) {
        PacketByteBuf body = new PacketByteBuf(Unpooled.buffer());
        body.writeString(name);
        body.writeInt((int) (x * 8)).writeInt(64 * 8).writeInt(0).writeFloat(1).writeByte(63);
        byte[] bytes = new byte[body.readableBytes()];
        body.readBytes(bytes);
        told.read(type, time, bytes, 0, bytes.length);
    }

    @Test
    void knowsTheSameSoundBesideItAndCloseInTime() {
        sound(0x29, 1000, "step.cloth", 10);
        assertTrue(told.has("step.cloth", 11.5, 64, 1, 1300));
        assertTrue(told.has("step.cloth", 10, 64, 0, 700), "the server can say so a moment later");
        assertFalse(told.has("step.grass", 10, 64, 0, 1000));
        assertFalse(told.has("step.cloth", 14, 64, 0, 1000));
        assertFalse(told.has("step.cloth", 10, 64, 0, 1500));
    }

    @Test
    void onlyReadsSounds() {
        sound(0x28, 1000, "step.cloth", 10);
        assertFalse(told.has("step.cloth", 10, 64, 0, 1000));
    }

    @Test
    void forgetsAndGoesBack() {
        sound(0x29, 1000, "dig.stone", 10);
        var then = told.mark();
        told.after(1300);
        assertTrue(told.has("dig.stone", 10, 64, 0, 1300));
        told.after(1500);
        assertFalse(told.has("dig.stone", 10, 64, 0, 1300));
        told.back(then);
        assertTrue(told.has("dig.stone", 10, 64, 0, 1300));
    }
}
