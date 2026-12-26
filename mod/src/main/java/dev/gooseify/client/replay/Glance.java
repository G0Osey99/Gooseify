package dev.gooseify.client.replay;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.network.PacketByteBuf;

import java.util.Arrays;

/**
 * What the screen of whoever recorded did from one tick to the next: how their steps rocked the view, and where the mouse
 * had turned it in each frame. A tick knows only where it was in the end.
 */
record Glance(float bob, float tilt, float walked, float[] frames) {
    /** For each frame: how far it was from one tick to the next, yaw and pitch. */
    private static final int NUMBERS = 3, BYTES = 1 + 2 * Float.BYTES;

    /** Throws if it makes no sense: a camera would never get over it. */
    static Glance read(ByteBuf from) {
        float bob = finite(from), tilt = finite(from), walked = finite(from);
        float[] frames = new float[from.readableBytes() / BYTES * NUMBERS];
        for (int i = 0; i < frames.length; i += NUMBERS) {
            frames[i] = from.readUnsignedByte() / 256f;
            frames[i + 1] = finite(from);
            frames[i + 2] = finite(from);
        }
        return new Glance(bob, tilt, walked, frames);
    }

    private static float finite(ByteBuf from) {
        float number = from.readFloat();
        if (!Float.isFinite(number)) throw new IllegalArgumentException("Not a number");
        return number;
    }

    /** Where they looked this far from one tick, when it was here, to the next, when it was there. */
    static Steps.Look between(Steps.Look here, Steps.Look there, float partial) {
        float[] frames = there.frames();
        float part = 0, yaw = here.yaw(), pitch = here.pitch();
        for (int i = 0; i < frames.length && frames[i] <= partial; i += NUMBERS) {
            part = frames[i];
            yaw = frames[i + 1];
            pitch = frames[i + 2];
        }
        float next = 1, toYaw = there.yaw(), toPitch = there.pitch();
        for (int i = frames.length - NUMBERS; i >= 0 && frames[i] > partial; i -= NUMBERS) {
            next = frames[i];
            toYaw = frames[i + 1];
            toPitch = frames[i + 2];
        }
        float by = next > part ? Math.clamp((partial - part) / (next - part), 0, 1) : 1;
        return new Steps.Look(here.tick(), yaw + Steps.near(toYaw - yaw) * by, pitch + (toPitch - pitch) * by, null);
    }

    /** Gathers it while recording, on the game's thread. */
    static final class Taker {
        /** Of a tick. Frames closer together than this say nothing new. */
        private static final float APART = 1 / 28f;
        private static final int MOST = 30;
        /** Nobody could see it. */
        private static final float STILL = 0.0005f;

        private final float[] frames = new float[MOST * NUMBERS];
        private int size;
        private float yaw = Float.NaN, pitch, bob, tilt, walked = Float.NaN;

        /** The game is about to draw one, this far from the last tick to the next. */
        void frame(float partial, float yaw, float pitch) {
            if (size >= NUMBERS && partial - frames[size - NUMBERS] < APART) return;
            // While the mouse rests, the first and the last frame say it all.
            if (rests(size - NUMBERS, yaw, pitch) && rests(size - 2 * NUMBERS, yaw, pitch)) size -= NUMBERS;
            if (size == frames.length) return;
            frames[size++] = partial;
            frames[size++] = yaw;
            frames[size++] = pitch;
        }

        private boolean rests(int at, float yaw, float pitch) {
            return at >= 0 && frames[at + 1] == yaw && frames[at + 2] == pitch;
        }

        /** After a tick, everything since the last one. Null if nothing changed. */
        PacketByteBuf take(PlayerEntity player) {
            return take(player.yaw, player.pitch, player.bob, player.tilt, player.walkDistance);
        }

        PacketByteBuf take(float yaw, float pitch, float bob, float tilt, float walked) {
            // Someone who stops only ever comes nearer to not rocking at all.
            if (bob < STILL) bob = 0;
            if (Math.abs(tilt) < STILL) tilt = 0;
            boolean turned = false;
            for (int i = 0; i < size; i += NUMBERS) turned |= !rests(i, yaw, pitch) || yaw != this.yaw || pitch != this.pitch;
            float[] seen = Arrays.copyOf(frames, turned ? size : 0);
            boolean same = seen.length == 0 && bob == this.bob && tilt == this.tilt && walked == this.walked;
            this.yaw = yaw;
            this.pitch = pitch;
            this.bob = bob;
            this.tilt = tilt;
            this.walked = walked;
            size = 0;
            if (same) return null;
            PacketByteBuf out = Packets.buffer();
            out.writeFloat(bob).writeFloat(tilt).writeFloat(walked);
            for (int i = 0; i < seen.length; i += NUMBERS) out.writeByte((int) Math.clamp(seen[i] * 256, 0, 255)).writeFloat(seen[i + 1]).writeFloat(seen[i + 2]);
            return out;
        }
    }
}
