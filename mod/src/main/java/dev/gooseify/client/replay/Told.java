package dev.gooseify.client.replay;

import net.minecraft.network.PacketByteBuf;

import java.util.ArrayList;
import java.util.List;

/** The sounds the server told the recorder of, from a moment ago to a moment ahead. */
final class Told {
    private static final int SOUND = 0x29;
    /** A server says where someone is up to a tenth of a second after it says what they sound like, and the game takes three ticks to get them there. */
    private static final int APART = 400;
    /** In blocks. */
    private static final double BESIDE = 3;

    /** In milliseconds of the recording. */
    record Sound(int time, String name, double x, double y, double z) {
    }

    private final List<Sound> sounds = new ArrayList<>();

    /** A record that's yet to be played. */
    void read(int type, int time, byte[] bytes, int from, int size) {
        if (type != SOUND) return;
        PacketByteBuf body = Packets.wrap(bytes, from, size);
        sounds.add(new Sound(time, body.readString(256), body.readInt() / 8.0, body.readInt() / 8.0, body.readInt() / 8.0));
    }

    /** Forgets what's too long before this time. */
    void after(double time) {
        sounds.removeIf(sound -> sound.time < time - APART);
    }

    /** Whether this one is among them. */
    boolean has(String name, double x, double y, double z, double time) {
        for (Sound sound : sounds) {
            double dx = sound.x - x, dy = sound.y - y, dz = sound.z - z;
            if (Math.abs(sound.time - time) <= APART && dx * dx + dy * dy + dz * dz <= BESIDE * BESIDE && sound.name.equals(name)) return true;
        }
        return false;
    }

    List<Sound> mark() {
        return List.copyOf(sounds);
    }

    void back(List<Sound> mark) {
        sounds.clear();
        sounds.addAll(mark);
    }
}
