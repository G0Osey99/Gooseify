package dev.gooseify.client.replay;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.video.AacDecoder;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.function.ToDoubleFunction;

/** What the other apps on the computer played while a game was recorded, each as loud as the player wants it now. */
final class Tapes {
    static final int RATE = Tape.RATE;
    /** Slower or faster than that, sound is nothing anyone wants to hear. */
    private static final double SLOWEST = 0.5, FASTEST = 2;
    /** Samples that are kept unpacked. A power of two. */
    private static final int KEPT = 1 << 18;
    /** In milliseconds: how much later than it was heard a sound can have been written down. Capturing holds on to 4 seconds when the computer is busy. */
    private static final int LATE = 4500;
    /** In samples: how much may be known before the stretch that's asked for, and how far a time can be off. */
    private static final int NEAR = RATE / 4;

    private static final class Voice {
        final String app;
        final AacDecoder decoder = new AacDecoder();
        final short[] kept = new short[KEPT * 2];
        /** Where the last packet belongs, where the next can belong at the earliest, and where what's known ends. */
        long last = Long.MIN_VALUE, free = Long.MIN_VALUE, end;
        double loud = -1;

        Voice(String app) {
            this.app = app;
        }
    }

    private final Track track;
    private final ReplayFile file;
    private final Voice[] voices;
    private final ToDoubleFunction<String> levels;
    private final short[] unpacked = new short[AacDecoder.FRAME * 2];
    /** Where the last stretch that was asked for ends, and where everything was forgotten last. In samples. */
    private long heard = Long.MIN_VALUE, fresh;
    private boolean waiting, over;

    /** @param levels how loud the player wants an app, from 0 to 1 */
    Tapes(ReplayFile file, List<ReplayInfo.App> apps, ToDoubleFunction<String> levels) {
        this.file = file;
        this.levels = levels;
        track = new Track(file);
        voices = new Voice[apps.size()];
        for (int i = 0; i < voices.length; i++) voices[i] = new Voice(apps.get(i).id());
    }

    static boolean hears(double speed) {
        return speed >= SLOWEST && speed <= FASTEST;
    }

    /** Nothing was recorded, or the player wants none of it. */
    boolean isSilent() {
        for (Voice voice : voices) if (voice.loud > 0 || levels.applyAsDouble(voice.app) > 0) return false;
        return true;
    }

    /** Adds what was heard from a time on, which is in samples, and that many times as fast. Left and right after each other. */
    void mix(float[] out, int length, double at, double speed) {
        if (!hears(speed) || isSilent()) return;
        long from = (long) Math.floor(at), to = (long) Math.ceil(at + length * speed) + 1;
        try {
            read(from, to);
        } catch (IOException e) {
            // The rest of the replay goes as far as it can.
            Gooseify.LOG.warn("Can't read the sound of other apps", e);
            over = true;
        }
        for (Voice voice : voices) {
            double loud = levels.applyAsDouble(voice.app), was = voice.loud < 0 ? loud : voice.loud;
            voice.loud = loud;
            if (loud <= 0 && was <= 0) continue;
            for (int i = 0; i < length; i++) {
                double where = at + i * speed;
                long whole = (long) Math.floor(where);
                float part = (float) (where - whole), volume = (float) (was + (loud - was) * i / length) / 32768;
                for (int ear = 0; ear < 2; ear++) out[i * 2 + ear] += (sample(voice, whole, ear) * (1 - part) + sample(voice, whole + 1, ear) * part) * volume;
            }
        }
    }

    private static short sample(Voice voice, long at, int ear) {
        return at >= voice.end || at < voice.end - KEPT ? 0 : voice.kept[(int) (at & KEPT - 1) * 2 + ear];
    }

    private void read(long from, long to) throws IOException {
        // Elsewhere: a little before is still known, and a little on is soon there.
        if (heard == Long.MIN_VALUE || from < heard - NEAR || from > heard + RATE) {
            for (Voice voice : voices) {
                voice.decoder.reset();
                voice.last = voice.free = Long.MIN_VALUE;
                voice.end = from;
                Arrays.fill(voice.kept, (short) 0);
            }
            fresh = from;
            track.seek((int) Math.clamp(from * 1000 / RATE - 100, 0, Integer.MAX_VALUE));
            waiting = over = false;
        }
        heard = to;
        long until = to * 1000 / RATE + LATE;
        while (!over) {
            if (!waiting && !track.next()) {
                over = true;
                return;
            }
            waiting = track.time() > until;
            if (waiting) return;
            if (track.type() == Packets.APP && track.size() > 5) unpack(track.bytes(), track.from(), track.size());
        }
    }

    private void unpack(byte[] bytes, int from, int size) {
        int which = bytes[from] & 255;
        if (which >= voices.length) return;
        Voice voice = voices[which];
        long at = (bytes[from + 1] & 255) << 24 | (bytes[from + 2] & 255) << 16 | (bytes[from + 3] & 255) << 8 | bytes[from + 4] & 255;
        // A file can say anything, and the same thing a million times.
        if (at < fresh - RATE || at > heard + (long) LATE * RATE / 1000 + NEAR || at < voice.free) return;
        voice.free = at + AacDecoder.FRAME;
        boolean on = at == voice.last + AacDecoder.FRAME;
        if (!on) voice.decoder.reset();
        try {
            voice.decoder.decode(bytes, from + 5, size - 5, unpacked);
        } catch (IOException e) {
            voice.last = Long.MIN_VALUE;
            return;
        }
        voice.last = at;
        // The first one in a row only begins the sound: before it there was silence, or it's one that was cut into.
        if (on) put(voice, at);
    }

    private void put(Voice voice, long at) {
        // Nothing was written down for what was silent.
        for (long quiet = Math.max(voice.end, at - KEPT); quiet < at; quiet++) {
            int slot = (int) (quiet & KEPT - 1) * 2;
            voice.kept[slot] = voice.kept[slot + 1] = 0;
        }
        for (int i = 0; i < AacDecoder.FRAME; i++) {
            int slot = (int) (at + i & KEPT - 1) * 2;
            voice.kept[slot] = unpacked[i * 2];
            voice.kept[slot + 1] = unpacked[i * 2 + 1];
        }
        voice.end = Math.max(voice.end, at + AacDecoder.FRAME);
    }
}
