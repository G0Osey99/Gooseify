package dev.gooseify.client.module.pvp;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.config.Config;
import dev.gooseify.client.ui.Notices;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import paulscode.sound.SoundSystem;
import paulscode.sound.SoundSystemConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** Plays the player's own files. The game itself only plays what's in a resource pack. */
public final class SoundFiles {
    private static final List<String> TYPES = List.of("ogg", "wav");
    private static final long LARGEST = 4L << 20;
    /** How long to go without looking whether a file has changed. */
    private static final long FRESH = 2000;

    /** key: names this version of the file for the sound system. sound: read on another thread, and null if it can't be. */
    private record Found(String key, long at, CompletableFuture<SoundReader.Samples> sound) {
    }

    /** has: the keys of what it was given already, which it keeps. */
    private record Engine(SoundSystem system, Set<String> has) {
    }

    private static final Map<String, Found> FOUND = new HashMap<>();
    private static volatile Engine engine;
    private static int played;

    private SoundFiles() {
    }

    /** The game's own sound system, new after every reload. */
    public static void use(SoundSystem started) {
        engine = new Engine(started, new HashSet<>());
    }

    /** It's about to stop, and can't be used from here on. */
    public static void stopped() {
        engine = null;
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

    /** False if there's no such file. The first time, it's heard once the file has been read. */
    static boolean play(String name, float volume) {
        Found found = find(name);
        if (found.sound == null) return false;
        if (found.sound.isDone()) start(found, volume);
        else found.sound.thenRun(() -> Minecraft.getInstance().executeTask(() -> start(found, volume)));
        return true;
    }

    private static void start(Found found, float volume) {
        SoundReader.Samples sound = found.sound.join();
        Engine now = engine;
        if (sound == null || now == null) return;  // it can't be played, or sound is off or still starting
        Entity ear = Minecraft.getInstance().player;
        float x = ear == null ? 0 : (float) ear.x, y = ear == null ? 0 : (float) ear.y + ear.getEyeHeight(), z = ear == null ? 0 : (float) ear.z;
        String source = "gooseify-" + played++ % 1000;
        try {
            if (now.has.add(found.key)) now.system.loadSound(sound.bytes(), sound.format(), found.key);
            now.system.newSource(false, source, found.key, false, x, y, z, SoundSystemConfig.ATTENUATION_NONE, 0);
            now.system.setVolume(source, volume);
            now.system.play(source);
            now.system.setTemporary(source, true);
        } catch (RuntimeException e) {
            // It can stop at any moment, and a sound isn't worth a crash.
            Gooseify.LOG.warn("Can't play {}", found.key, e);
        }
    }

    private static Found find(String name) {
        long now = System.currentTimeMillis();
        Found known = FOUND.get(name);
        if (known != null && now - known.at < FRESH) return known;
        Found found = new Found("", now, null);
        for (String type : TYPES) {
            Path file = Config.folder().resolve("sounds").resolve(name + "." + type);
            try {
                if (!Files.isRegularFile(file) || Files.size(file) > LARGEST) continue;
                // Without a dot, or the sound system would look for a file of that name when it has lost the sound.
                String key = "gooseify-" + name + "-" + type + "-" + Files.getLastModifiedTime(file).toMillis();
                found = new Found(key, now, known != null && known.key.equals(key) ? known.sound : CompletableFuture.supplyAsync(() -> read(file)));
                break;
            } catch (IOException e) {
                Gooseify.LOG.warn("Can't look at {}", file, e);
            }
        }
        FOUND.put(name, found);
        return found;
    }

    private static SoundReader.Samples read(Path file) {
        try {
            return SoundReader.read(file);
        } catch (IOException e) {
            Gooseify.LOG.warn("Can't read {}", file, e);
            Notices.show(Notices.Kind.BAD, "Can't play " + file.getFileName(), e.getMessage());
            return null;
        }
    }
}
