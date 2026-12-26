package dev.gooseify.client.replay;

import dev.gooseify.client.Gooseify;
import io.netty.buffer.ByteBuf;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/** One world being recorded. Packets arrive on the network's thread and the player's own moves on the game's; a third writes them down. */
final class Recording {
    /** So the network's thread never waits for the disk. */
    static final ExecutorService WORK = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Gooseify replays");
        thread.setDaemon(true);
        return thread;
    });
    private static final int SECONDS = 5000, FULL = 1 << 20, MOST_MARKS = 200;
    /** Bytes that may wait for the disk. More than that means it has stopped. */
    private static final int MOST_WAITING = 64 << 20;

    final ReplayInfo info = new ReplayInfo();
    final Path path;
    /** The player pressed the key for this one, so it's not for us to throw away. */
    final boolean byHand;
    private final long from = System.nanoTime();
    private final List<Runnable> waiting = new ArrayList<>();
    private Records block = new Records(1 << 16);
    private int start, last;
    private final AtomicLong queued = new AtomicLong();
    private final List<String> apps = new ArrayList<>();
    private boolean begun, ended;
    private ReplayFile file;
    volatile boolean failed;

    Recording(Path path, boolean byHand) {
        this.path = path;
        this.byHand = byHand;
        info.started = System.currentTimeMillis();
        info.version = Gooseify.version();
    }

    /** In milliseconds since it began. */
    int time() {
        return (int) ((System.nanoTime() - from) / 1_000_000);
    }

    synchronized void add(int type, ByteBuf body) {
        if (ended || failed) return;
        int now = Math.max(last, time());
        if (block.length == 0) start = last = now;
        block.add(now - last, type, body);
        last = now;
        if (now - start >= SECONDS || block.length >= FULL) flush();
    }

    private void flush() {
        if (block.length == 0) return;
        Records full = block;
        int from = start, to = last;
        block = new Records(1 << 16);
        if (queued.addAndGet(full.length) > MOST_WAITING) failed = true;
        write(() -> {
            queued.addAndGet(-full.length);
            file.add(full.bytes, full.length, from, to);
            info.length = to;
            file.write(info);
        });
    }

    /** The world it starts in, from the game's thread. Everything that came in since waits for this. */
    synchronized void begin(List<Records> world) {
        if (begun || ended) return;
        begun = true;
        WORK.execute(() -> attempt(() -> {
            Files.createDirectories(path.getParent());
            file = ReplayFile.create(path, info);
            for (Records part : world) file.add(part.bytes, part.length, 0, 0);
        }));
        waiting.forEach(WORK::execute);
        waiting.clear();
    }

    /** Another app whose sound comes from now on. Returns its number, or -1 if there are too many or it's over. */
    synchronized int app(String id, String name) {
        if (ended || failed) return -1;
        int number = apps.indexOf(id);
        if (number >= 0) return number;
        if (apps.size() == ReplayInfo.MOST_APPS) return -1;
        apps.add(id);
        write(() -> info.apps.add(new ReplayInfo.App(id, name)));
        return apps.size() - 1;
    }

    /** Where a moment is in it, in samples of sound. */
    long sample(long nanos) {
        return Math.round((nanos - from) * (Tape.RATE / 1e9));
    }

    synchronized void mark(String label) {
        int at = time();
        write(() -> {
            if (info.marks.size() < MOST_MARKS) info.marks.add(new ReplayInfo.Mark(at, label));
        });
    }

    synchronized void about(String game, String map) {
        write(() -> {
            info.game = game;
            if (!map.isEmpty()) info.map = map;
        });
    }

    private interface Step {
        void run() throws IOException;
    }

    private void write(Step step) {
        Runnable job = () -> {
            if (file != null) attempt(step);
        };
        if (begun) WORK.execute(job);
        else waiting.add(job);
    }

    private void attempt(Step step) {
        if (failed) return;
        try {
            step.run();
        } catch (IOException e) {
            Gooseify.LOG.warn("Couldn't record", e);
            failed = true;
        }
    }

    boolean hasBegun() {
        return begun;
    }

    /** Then runs next on the writing thread, with the file closed. Not kept: it's deleted. */
    synchronized void end(boolean keep, Runnable next) {
        if (ended) return;
        flush();
        ended = true;
        waiting.clear();
        WORK.execute(() -> {
            try {
                if (file == null) {
                    if (failed) Files.deleteIfExists(path);
                    return;
                }
                attempt(() -> file.write(info));
                file.close();
                if (!keep) Files.deleteIfExists(path);
            } catch (IOException e) {
                Gooseify.LOG.warn("Couldn't finish {}", path, e);
            }
            next.run();
        });
    }
}
