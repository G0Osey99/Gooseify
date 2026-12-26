package dev.gooseify.client.replay;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Goes through a replay's records in order. The next block is read ahead, so playing never waits for the disk. */
final class Track {
    /** Somewhere in it, to come back to. */
    record Spot(int block, int at, int time) {
    }

    private final ReplayFile file;
    private Records.Reader reader;
    private int block = -1, time;
    private boolean ended;
    private Spot before;
    private CompletableFuture<byte[]> ahead;
    private int aheadOf = -1;

    Track(ReplayFile file) {
        this.file = file;
    }

    /** Goes to the next record. False at the end. */
    boolean next() throws IOException {
        int at = reader == null ? 0 : reader.at();
        while (reader == null || !reader.next()) {
            if (ended || block + 1 >= file.blocks().size()) {
                ended = true;
                return false;
            }
            enter(block + 1);
            at = 0;
        }
        before = new Spot(block, at, time);
        time += reader.after;
        return true;
    }

    private void enter(int next) throws IOException {
        byte[] raw;
        try {
            raw = aheadOf == next && ahead != null ? ahead.join() : read(next);
        } catch (CompletionException e) {
            throw new IOException(e.getCause());
        }
        reader = new Records.Reader(raw, raw.length);
        block = next;
        time = file.blocks().get(next).start();
        aheadOf = next + 1;
        ahead = aheadOf >= file.blocks().size() ? null : CompletableFuture.supplyAsync(() -> {
            try {
                return read(next + 1);
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        });
    }

    private byte[] read(int which) throws IOException {
        synchronized (file) {
            return file.read(file.blocks().get(which));
        }
    }

    /** Before everything from that time on, and some seconds earlier at most. */
    void seek(int from) throws IOException {
        var blocks = file.blocks();
        int to = 0;
        while (to + 1 < blocks.size() && blocks.get(to + 1).start() <= from) to++;
        // One can begin just when the one before it ends.
        while (to > 0 && blocks.get(to).start() == from) to--;
        to(new Spot(to, 0, blocks.get(to).start()));
    }

    Spot spot() {
        return new Spot(block, reader.at(), time);
    }

    /** Just before the record it is at. */
    Spot before() {
        return before;
    }

    void to(Spot spot) throws IOException {
        ended = false;
        if (block != spot.block) enter(spot.block);
        reader.to(spot.at);
        time = spot.time;
    }

    /** Of the record it is at: when, what, and where its bytes are. */
    int time() {
        return time;
    }

    int type() {
        return reader.type;
    }

    byte[] bytes() {
        return reader.bytes;
    }

    int from() {
        return reader.from;
    }

    int size() {
        return reader.size;
    }
}
