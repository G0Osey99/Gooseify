package dev.gooseify.client.module.pvp;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.config.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import paulscode.sound.SoundSystem;
import paulscode.sound.SoundSystemConfig;
import paulscode.sound.SoundSystemException;
import paulscode.sound.codecs.CodecWav;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Plays the player's own files. The game itself only plays what's in a resource pack. */
public final class SoundFiles {
    private static final List<String> TYPES = List.of("ogg", "wav");
    /** The whole file is kept in memory, and a sound for a hit is short. */
    private static final long LARGEST = 4L << 20;
    /** How long to go without looking whether a file has changed. */
    private static final long FRESH = 2000;

    /** key: names this version of the file for the sound system, which keeps every one it has read. Null: no file. */
    private record Found(Path file, String key, long at) {
    }

    private static final Map<String, Found> FOUND = new HashMap<>();
    private static volatile SoundSystem system;
    private static int played;

    private SoundFiles() {
    }

    /** The game's own sound system, new after every reload. */
    public static void use(SoundSystem started) {
        try {
            SoundSystemConfig.setCodec("wav", CodecWav.class);
        } catch (SoundSystemException e) {
            Gooseify.LOG.warn("WAV sounds won't play", e);
        }
        system = started;
    }

    static Path folder() {
        Path folder = Config.folder().resolve("sounds");
        try {
            Files.createDirectories(folder);
        } catch (IOException e) {
            Gooseify.LOG.warn("Can't make {}", folder, e);
        }
        return folder;
    }

    /** False if there's no such file. It's read on the sound system's own thread. */
    static boolean play(String name, float volume) {
        Found found = find(name);
        if (found.key == null) return false;
        SoundSystem now = system;
        if (now == null) return true;  // sound is off, or still starting
        Entity ear = Minecraft.getInstance().player;
        float x = ear == null ? 0 : (float) ear.x, y = ear == null ? 0 : (float) ear.y + ear.getEyeHeight(), z = ear == null ? 0 : (float) ear.z;
        String source = "gooseify-" + played++ % 1000;
        try {
            now.newSource(false, source, found.file.toUri().toURL(), found.key, false, x, y, z, SoundSystemConfig.ATTENUATION_NONE, 0);
        } catch (IOException e) {
            Gooseify.LOG.warn("Can't play {}", found.file, e);
            return false;
        }
        now.setVolume(source, volume);
        now.play(source);
        now.setTemporary(source, true);
        return true;
    }

    private static Found find(String name) {
        long now = System.currentTimeMillis();
        Found known = FOUND.get(name);
        if (known != null && now - known.at < FRESH) return known;
        Found found = new Found(null, null, now);
        for (String type : TYPES) {
            Path file = Config.folder().resolve("sounds").resolve(name + "." + type);
            try {
                if (!Files.isRegularFile(file) || Files.size(file) > LARGEST) continue;
                found = new Found(file, name + "-" + Files.getLastModifiedTime(file).toMillis() + "." + type, now);
                break;
            } catch (IOException e) {
                Gooseify.LOG.warn("Can't look at {}", file, e);
            }
        }
        FOUND.put(name, found);
        return found;
    }
}
