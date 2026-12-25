package dev.gooseify.dev;

import dev.gooseify.client.module.pvp.SoundFiles;
import paulscode.sound.Library;
import paulscode.sound.Source;
import paulscode.sound.SoundSystem;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

/** What the game's sound system was given to play, since nobody listens to a test. */
final class Sounds {
    private static final Set<String> CHECKED = new HashSet<>();

    private Sounds() {
    }

    private static Map<String, Source> sources() {
        try {
            Field engine = SoundFiles.class.getDeclaredField("engine"), library = SoundSystem.class.getDeclaredField("soundLibrary");
            engine.setAccessible(true);
            library.setAccessible(true);
            Object running = engine.get(null);
            if (running == null) return Map.of();
            Field system = running.getClass().getDeclaredField("system");
            system.setAccessible(true);
            return Map.copyOf(((Library) library.get(system.get(running))).getSources());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** How many with this in their name that weren't counted before. */
    static int heard(String name) {
        int found = 0;
        for (var source : sources().entrySet()) {
            if (source.getValue().filenameURL.getFilename().contains(name) && CHECKED.add(source.getKey())) found++;
        }
        return found;
    }

    static Set<String> names() {
        Set<String> names = new TreeSet<>();
        for (Source source : sources().values()) names.add(source.filenameURL.getFilename());
        return names;
    }

    /** What people do have: an MP3 with another name. The game's own reader never comes back from one. */
    static void broken(Path file) {
        byte[] music = new byte[50_000];
        new Random(1).nextBytes(music);
        System.arraycopy(new byte[]{'I', 'D', '3', 3, 0}, 0, music, 0, 5);
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, music);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static void beep(Path file) {
        byte[] samples = new byte[2 * 22050 / 2];
        for (int i = 0; i < samples.length / 2; i++) {
            int level = (int) (Math.sin(i * 2 * Math.PI * 660 / 22050) * 6000);
            samples[i * 2] = (byte) level;
            samples[i * 2 + 1] = (byte) (level >> 8);
        }
        AudioFormat format = new AudioFormat(22050, 16, 1, true, false);
        try {
            Files.createDirectories(file.getParent());
            AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(samples), format, samples.length / 2), AudioFileFormat.Type.WAVE, file.toFile());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
