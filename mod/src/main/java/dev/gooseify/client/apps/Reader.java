package dev.gooseify.client.apps;

import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.util.ArrayList;
import java.util.List;

/**
 * Fetches sound the moment it's there. Windows keeps only some 30 ms of what an app plays for us, so this thread does nothing else, and goes first when
 * the computer is busy.
 */
final class Reader extends Thread {
    private static final int PATIENCE = 2000;
    /** In ms. When a microphone is pulled out there may be no signal any more, and only reading tells. */
    private static final int LONGEST = 500;

    private final Clock clock;
    private final MemorySegment event;
    private volatile Stream[] streams = {};
    private volatile boolean closed;

    Reader(Clock clock) throws IOException {
        super("Gooseify app sounds, reading");
        this.clock = clock;
        event = Windows.event();
        if (event.address() == 0) throw new IOException("Windows has no more events");
        setDaemon(true);
        setPriority(MAX_PRIORITY);
        start();
    }

    /** What Windows has to signal when there's something to read. */
    MemorySegment event() {
        return event;
    }

    /** From one thread only, as is removing. */
    void add(Stream stream) {
        List<Stream> more = new ArrayList<>(List.of(streams));
        more.add(stream);
        streams = more.toArray(Stream[]::new);
    }

    void remove(Stream stream) {
        List<Stream> less = new ArrayList<>(List.of(streams));
        less.remove(stream);
        streams = less.toArray(Stream[]::new);
    }

    @Override
    public void run() {
        int entered = Windows.enter();
        MemorySegment hurry = Windows.hurry();
        try {
            while (!closed) {
                Windows.await(event, LONGEST);
                for (Stream stream : streams) stream.read(clock);
            }
        } finally {
            if (hurry.address() != 0) Windows.calm(hurry);
            if (entered >= 0) Windows.leave();
        }
    }

    /** Once every stream is closed. */
    void end() {
        closed = true;
        Windows.signal(event);
        try {
            join(PATIENCE);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        // If it's still in there, one lost event is better than one used after it's gone.
        if (!isAlive()) Windows.close(event);
    }
}
