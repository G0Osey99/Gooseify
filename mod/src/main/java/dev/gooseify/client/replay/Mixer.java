package dev.gooseify.client.replay;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.mixin.replay.SoundEngineInvoker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sound.Sound;
import net.minecraft.client.sound.SoundCategory;
import net.minecraft.client.sound.SoundPool;
import net.minecraft.client.sound.instance.SoundInstance;
import net.minecraft.client.sound.instance.TickableSoundInstance;
import net.minecraft.resource.Identifier;
import paulscode.sound.SoundBuffer;
import paulscode.sound.codecs.CodecJOrbis;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The sounds of a clip, worked out for two ears the way the game would have played them, but by the clip's own clock. */
final class Mixer {
    /** Left and right after each other if there are two channels. */
    private record Recorded(float[] samples, int channels, float rate) {
        int length() {
            return samples.length / channels;
        }

        float at(int sample, int channel) {
            return sample < length() ? samples[sample * channels + (channels == 1 ? 0 : channel)] : 0;
        }
    }

    private static final class Voice {
        final SoundInstance sound;
        final Recorded recorded;
        final float volume;
        final double step;
        int delay;
        double at;
        /** How loud it was for each ear when the last frame ended. Below 0 before its first. */
        float left = -1, right;

        Voice(SoundInstance sound, Recorded recorded, float volume, double step, int delay) {
            this.sound = sound;
            this.recorded = recorded;
            this.volume = volume;
            this.step = step;
            this.delay = delay;
        }
    }

    private static final Recorded NOTHING = new Recorded(new float[0], 1, 1);

    private final int rate;
    private final List<Voice> voices = new ArrayList<>();
    private final Map<Identifier, Recorded> known = new HashMap<>();
    private float[] mixed = new float[0];

    Mixer(int rate) {
        this.rate = rate;
    }

    /** One the game wants to play, after so many ticks. The player's master volume doesn't count, or a quiet game would make a quiet clip. */
    void add(SoundInstance sound, int delay) {
        SoundPool pool = Minecraft.getInstance().getSoundManager().get(sound.getLocation());
        Sound one = pool == null ? null : pool.get();
        // The only long ones are music.
        if (one == null || one.isStream()) return;
        SoundCategory category = pool.getCategory();
        float volume = (float) Math.clamp(sound.getVolume() * one.getVolume(), 0, 1);
        if (category != null && category != SoundCategory.MASTER) volume *= Minecraft.getInstance().options.getSoundCategoryVolume(category) * Playback.loudness();
        Recorded recorded = known.computeIfAbsent(one.getLocation(), Mixer::read);
        if (volume <= 0 || recorded.length() == 0) return;
        double pitch = Math.clamp(sound.getPitch() * one.getPitch(), 0.5, 2);
        voices.add(new Voice(sound, recorded, volume, pitch * recorded.rate / rate, delay));
    }

    private static Recorded read(Identifier location) {
        CodecJOrbis codec = new CodecJOrbis();
        try {
            if (!codec.initialize(SoundEngineInvoker.gooseify$url(location))) return NOTHING;
            SoundBuffer all = codec.readAll();
            if (all == null || all.audioData == null) return NOTHING;
            float[] samples = new float[all.audioData.length / 2];
            for (int i = 0; i < samples.length; i++) samples[i] = (short) (all.audioData[i * 2] & 255 | all.audioData[i * 2 + 1] << 8) / 32768f;
            return new Recorded(samples, all.audioFormat.getChannels(), all.audioFormat.getSampleRate());
        } catch (RuntimeException e) {
            Gooseify.LOG.warn("Can't read the sound {}", location, e);
            return NOTHING;
        } finally {
            codec.cleanup();
        }
    }

    void tick() {
        voices.removeIf(voice -> {
            if (voice.delay > 0) voice.delay--;
            if (!(voice.sound instanceof TickableSoundInstance moving)) return false;
            moving.tick();
            return moving.isStopped();
        });
    }

    /** The next part, as heard from the camera. Left and right after each other. */
    void mix(short[] out, int length, Lens ear, Tapes tapes, double at, double speed) {
        if (mixed.length < length * 2) mixed = new float[length * 2];
        Arrays.fill(mixed, 0, length * 2, 0);
        voices.removeIf(voice -> voice.delay <= 0 && !play(voice, length, ear));
        tapes.mix(mixed, length, at, speed);
        for (int i = 0; i < length * 2; i++) out[i] = (short) (soft(mixed[i]) * 32767);
    }

    /** False once it's over. */
    private boolean play(Voice voice, int length, Lens ear) {
        SoundInstance sound = voice.sound;
        Recorded recorded = voice.recorded;
        float loud = voice.volume, side = 0;
        if (sound.getAttenuationType() == SoundInstance.Attenuation.LINEAR) {
            double dx = sound.getX() - ear.x, dy = sound.getY() - ear.y, dz = sound.getZ() - ear.z, away = Math.sqrt(dx * dx + dy * dy + dz * dz);
            loud *= (float) Math.max(0, 1 - away / (16 * Math.max(1, sound.getVolume())));
            // Right beside the camera it's in both ears.
            if (recorded.channels == 1) side = (float) (ear.across(dx, dz) / Math.max(1, away));
        }
        double turn = (side + 1) * Math.PI / 4;
        float left = loud * (float) Math.cos(turn), right = loud * (float) Math.sin(turn);
        if (voice.left < 0) {
            voice.left = left;
            voice.right = right;
        }
        int samples = recorded.length();
        for (int i = 0; i < length; i++) {
            if (voice.at >= samples) {
                if (!sound.isLooping()) return false;
                voice.at %= samples;
            }
            int whole = (int) voice.at;
            float part = (float) (voice.at - whole), t = i / (float) length;
            mixed[i * 2] += (recorded.at(whole, 0) * (1 - part) + recorded.at(whole + 1, 0) * part) * (voice.left + (left - voice.left) * t);
            mixed[i * 2 + 1] += (recorded.at(whole, 1) * (1 - part) + recorded.at(whole + 1, 1) * part) * (voice.right + (right - voice.right) * t);
            voice.at += voice.step;
        }
        voice.left = left;
        voice.right = right;
        return true;
    }

    /** Leaves quiet sounds alone and bends loud ones, so a crowded fight never crackles. */
    static float soft(float sample) {
        float size = Math.abs(sample);
        if (size <= 0.6f) return sample;
        return Math.copySign(0.6f + 0.4f * (1 - 1 / (1 + (size - 0.6f) / 0.4f)), sample);
    }
}
