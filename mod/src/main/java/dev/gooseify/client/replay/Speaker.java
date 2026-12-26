package dev.gooseify.client.replay;

import dev.gooseify.client.Gooseify;
import org.lwjgl.BufferUtils;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;

import java.nio.ShortBuffer;
import java.util.ArrayDeque;
import java.util.Arrays;

/** Plays the sound of the other apps along with a replay, beside the game's own sounds and through the same device. */
final class Speaker {
    /** Samples in a piece, and how many pieces wait to be played: long enough for a slow frame, and short enough to change with a click. */
    private static final int PIECE = 1024, WAITING = 9;
    /** In samples: how far it can be from the picture before it begins anew. */
    private static final double OFF = Tapes.RATE * 0.09;

    private final Tapes tapes;
    private final float[] mixed = new float[PIECE * 2];
    private final ShortBuffer samples = BufferUtils.createShortBuffer(PIECE * 2);
    private final ArrayDeque<Integer> spare = new ArrayDeque<>();
    private int source, waiting;
    /** Where in the replay the next piece begins, in samples, and how fast it's going. */
    private double next, speed;
    private boolean broken;

    Speaker(Tapes tapes) {
        this.tapes = tapes;
    }

    /** Every frame while it plays: the time is in milliseconds. */
    void play(double time, double at) {
        if (broken || !Tapes.hears(at) || tapes.isSilent()) {
            stop();
            return;
        }
        if (!AL.isCreated()) return;
        try {
            follow(time * Tapes.RATE / 1000, at);
        } catch (RuntimeException e) {
            Gooseify.LOG.warn("Can't play the sound of other apps", e);
            stop();
            broken = true;
        }
    }

    private void follow(double wanted, double at) {
        // The game begins with sound anew when the player changes some of its settings.
        if (source != 0 && !AL10.alIsSource(source)) {
            source = waiting = 0;
            spare.clear();
        }
        if (source == 0) {
            source = AL10.alGenSources();
            // There are only so many, and the game may have them all.
            if (source == 0) throw new IllegalStateException("OpenAL has no source left");
            AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
            AL10.alSourcef(source, AL10.AL_ROLLOFF_FACTOR, 0);
            for (int i = 0; i < WAITING; i++) spare.add(AL10.alGenBuffers());
        }
        boolean playing = AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) == AL10.AL_PLAYING;
        for (int done = playing ? AL10.alGetSourcei(source, AL10.AL_BUFFERS_PROCESSED) : 0; done > 0; done--) {
            spare.add(AL10.alSourceUnqueueBuffers(source));
            waiting--;
        }
        double now = next - (waiting * PIECE - AL10.alGetSourcei(source, AL11.AL_SAMPLE_OFFSET)) * speed;
        if (!playing || at != speed || Math.abs(now - wanted) > OFF * Math.max(1, at)) {
            empty();
            playing = false;
            next = wanted;
            speed = at;
        }
        while (!spare.isEmpty()) {
            Arrays.fill(mixed, 0);
            tapes.mix(mixed, PIECE, next, speed);
            samples.clear();
            for (float sample : mixed) samples.put((short) (Mixer.soft(sample) * 32767));
            samples.flip();
            int piece = spare.poll();
            AL10.alBufferData(piece, AL10.AL_FORMAT_STEREO16, samples, Tapes.RATE);
            AL10.alSourceQueueBuffers(source, piece);
            waiting++;
            next += PIECE * speed;
        }
        if (!playing) AL10.alSourcePlay(source);
    }

    private void empty() {
        AL10.alSourceStop(source);
        for (; waiting > 0; waiting--) spare.add(AL10.alSourceUnqueueBuffers(source));
    }

    /** Silent at once. */
    void stop() {
        if (source == 0 || waiting == 0) return;
        if (AL.isCreated() && AL10.alIsSource(source)) empty();
    }

    void close() {
        if (source == 0) return;
        if (AL.isCreated() && AL10.alIsSource(source)) {
            empty();
            AL10.alDeleteSources(source);
            spare.forEach(AL10::alDeleteBuffers);
        }
        source = 0;
        spare.clear();
    }
}
