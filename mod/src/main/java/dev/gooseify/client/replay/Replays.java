package dev.gooseify.client.replay;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.mixin.replay.MinecraftTasks;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.ui.Notices;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.FutureTask;
import java.util.stream.Stream;

/** The replays on this computer. */
public final class Replays {
    public record Replay(Path file, ReplayInfo info, long size) {
    }

    private static final long GIGABYTE = 1L << 30;

    public static final ReplayMod MOD = Modules.add(new ReplayMod());
    public static final Viewing VIEWING = new Viewing();
    private static volatile List<Replay> found = List.of();
    private static volatile boolean looking;
    /** Starred or named since the game started. What's on the disk about them can still be from before. */
    private static final Set<Path> SPARED = ConcurrentHashMap.newKeySet();

    private Replays() {
    }

    /** Loads this class, which adds the mod. */
    public static void register() {
    }

    public static Path folder() {
        return Minecraft.getInstance().gameDir.toPath().resolve("replays");
    }

    /** The newest first, as they were when last looked for. */
    public static List<Replay> all() {
        return found;
    }

    public static boolean isLooking() {
        return looking;
    }

    /** Reads the folder again, on another thread. */
    public static void look() {
        looking = true;
        Recording.WORK.execute(() -> {
            found = read();
            looking = false;
        });
    }

    private static List<Replay> read() {
        List<Replay> replays = new ArrayList<>();
        try (Stream<Path> files = Files.exists(folder()) ? Files.list(folder()) : Stream.empty()) {
            for (Path file : files.filter(f -> f.getFileName().toString().endsWith(ReplayFile.EXTENSION) && !Recorder.running(f)).toList()) {
                try {
                    replays.add(new Replay(file, ReplayFile.info(file), Files.size(file)));
                } catch (IOException e) {
                    Gooseify.LOG.warn("Can't read {}: {}", file.getFileName(), e.getMessage());
                }
            }
        } catch (IOException e) {
            Gooseify.LOG.warn("Can't list the replays", e);
        }
        replays.sort(Comparator.comparingLong((Replay replay) -> replay.info.started).reversed());
        return List.copyOf(replays);
    }

    /** One has just been finished. On the writing thread. */
    static void saved(Recording recording) {
        List<Replay> replays = new ArrayList<>(read());
        long room = room(), used = replays.stream().mapToLong(Replay::size).sum();
        for (Replay old : replays.reversed()) {
            if (used <= room) break;
            if (old.info.kept || !old.info.name.isEmpty() || SPARED.contains(old.file) || old.file.equals(recording.path)) continue;
            if (remove(old.file)) used -= old.size;
        }
        found = read();
        if (recording.byHand && !recording.failed) Notices.show(Notices.Kind.GOOD, "Replay saved", clock(recording.info.length) + " of " + recording.info.title());
    }

    /** Writes down what the player changed about one. */
    public static void changed(Replay replay) {
        if (replay.info.kept || !replay.info.name.isEmpty()) SPARED.add(replay.file);
        else SPARED.remove(replay.file);
        Recording.WORK.execute(() -> {
            try {
                ReplayFile.info(replay.file, replay.info);
                // The list may have been read again since, from before this.
                found = found.stream().map(other -> other.file.equals(replay.file) ? replay : other).toList();
            } catch (IOException e) {
                Gooseify.LOG.warn("Can't change {}", replay.file, e);
                Notices.show(Notices.Kind.BAD, "The replay wasn't changed", e.getMessage());
            }
        });
    }

    public static void delete(Replay replay) {
        found = found.stream().filter(other -> other != replay).toList();
        Recording.WORK.execute(() -> {
            if (!remove(replay.file)) Notices.show(Notices.Kind.BAD, "The replay wasn't deleted", "Another program may be using it");
            found = read();
        });
    }

    private static boolean remove(Path file) {
        try {
            return Files.deleteIfExists(file);
        } catch (IOException e) {
            Gooseify.LOG.warn("Can't delete {}", file, e);
            return false;
        }
    }

    /** 1:02:03, or 4:07. */
    public static String clock(int milliseconds) {
        int seconds = milliseconds / 1000;
        return seconds < 3600 ? String.format("%d:%02d", seconds / 60, seconds % 60) : String.format("%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    /** 640 KB, 38 MB, or 1.2 GB. */
    public static String size(long bytes) {
        if (bytes >= GIGABYTE) return String.format("%.1f GB", bytes / (double) GIGABYTE);
        return bytes >= 1 << 20 ? (bytes >> 20) + " MB" : (bytes >> 10) + " KB";
    }

    public static long room() {
        return MOD.room.asInt() * GIGABYTE;
    }

    /** At the start of the next frame, in turn with the packets that are waiting for it. */
    static void afterPackets(Runnable task) {
        var tasks = ((MinecraftTasks) Minecraft.getInstance()).gooseify$tasks();
        synchronized (tasks) {
            tasks.add(new FutureTask<>(task, null));
        }
    }
}
