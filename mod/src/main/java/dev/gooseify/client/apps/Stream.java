package dev.gooseify.client.apps;

import org.apache.logging.log4j.LogManager;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_FLOAT_UNALIGNED;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;

/** What Windows records for us, of one process or the microphone. One thread opens and closes it, another reads it, and never both at once. */
final class Stream implements AutoCloseable {
    /** For {@link #open}. An app has no microphone's odd format to be brought to ours. */
    static final int LOOPBACK = 0x00020000, CONVERT = 0x88000000;
    private static final int SIGNALLED = 0x00040000;
    private static final int SILENT = 2, WRONG_TIME = 4;
    private static final int INITIALIZE = 3, START = 10, STOP = 11, SET_EVENT = 13, GET_SERVICE = 14;
    private static final int GET_BUFFER = 3, RELEASE_BUFFER = 4, NEXT_SIZE = 5;
    /** WAVEFORMATEXTENSIBLE for two channels of floats. */
    static final int FORMAT = 40;
    private static final MemorySegment FLOATS = Com.guid(Arena.global(), "00000003-0000-0010-8000-00AA00389B71");
    /** How much Windows is asked to keep for us, in seconds. For an app it keeps only 30 ms or so whatever it's asked. */
    private static final int KEPT = 1;
    private static final int LONGEST = Mix.RATE * KEPT;
    private static final long OLDEST = TimeUnit.SECONDS.toNanos(KEPT + 1), NEWEST = TimeUnit.MILLISECONDS.toNanos(200);
    private static final String CANT = "Windows can't record this";
    private static final MemorySegment MEMORY = MemorySegment.NULL.reinterpret(Long.MAX_VALUE);

    /** The process, or 0. */
    final int pid;
    private final Arena arena = Arena.ofShared();
    private final Com client;
    private final Mix.Voice voice;
    private final MemorySegment data = arena.allocate(ADDRESS), frames = arena.allocate(JAVA_INT), flags = arena.allocate(JAVA_INT), place = arena.allocate(JAVA_LONG),
            time = arena.allocate(JAVA_LONG);
    private Com reader;
    private float[] samples = new float[Mix.RATE / 50 * 2];
    private boolean closed;
    private volatile boolean over;

    private Stream(int pid, Com client, Mix.Voice voice) {
        this.pid = pid;
        this.client = client;
        this.voice = voice;
    }

    /**
     * Takes over the client, also if this fails.
     *
     * @param event what Windows signals when there's something to read
     */
    static Stream open(int pid, Com client, int flags, MemorySegment event, Mix.Voice voice) throws IOException {
        Stream stream = new Stream(pid, client, voice);
        try {
            stream.start(flags, event);
            return stream;
        } catch (Throwable e) {
            stream.close();
            throw e;
        }
    }

    private void start(int flags, MemorySegment event) throws IOException {
        initialize(client, flags, arena);
        Com.check(client.call(SET_EVENT, event), CANT);
        Com.check(client.call(GET_SERVICE, Com.Kind.READER.id, data), CANT);
        reader = new Com(Com.Kind.READER, data);
        Com.check(client.call(START), CANT);
    }

    /** By itself, this tells whether Windows can do it at all. */
    static void initialize(Com client, int flags, Arena arena) throws IOException {
        Com.check(client.call(INITIALIZE, 0, flags | SIGNALLED, KEPT * 10_000_000L, 0L, format(arena), MemorySegment.NULL), CANT);
    }

    static MemorySegment format(Arena arena) {
        int channels = 2, bytes = Float.BYTES * channels;
        MemorySegment format = arena.allocate(FORMAT, 8);
        format.set(JAVA_SHORT, 0, (short) 0xFFFE);
        format.set(JAVA_SHORT, 2, (short) channels);
        format.set(JAVA_INT, 4, Mix.RATE);
        format.set(JAVA_INT, 8, Mix.RATE * bytes);
        format.set(JAVA_SHORT, 12, (short) bytes);
        format.set(JAVA_SHORT, 14, (short) Float.SIZE);
        format.set(JAVA_SHORT, 16, (short) (FORMAT - 18));
        format.set(JAVA_SHORT, 18, (short) Float.SIZE);
        // Front left and front right.
        format.set(JAVA_INT, 20, 3);
        MemorySegment.copy(FLOATS, 0, format, 24, FLOATS.byteSize());
        return format;
    }

    /** There won't be any more, as when a microphone is pulled out. */
    boolean over() {
        return over;
    }

    /** Hands on all there is. */
    synchronized void read(Clock clock) {
        if (closed || over) return;
        try {
            over = !fetch(clock);
        } catch (Throwable e) {
            LogManager.getLogger("Gooseify").warn("Can't go on recording process {}", pid, e);
            over = true;
        }
    }

    private boolean fetch(Clock clock) {
        while (true) {
            if (reader.call(NEXT_SIZE, frames) < 0) return false;
            if (frames.get(JAVA_INT, 0) == 0) return true;
            if (reader.call(GET_BUFFER, data, frames, flags, place, time) < 0) return false;
            int count = frames.get(JAVA_INT, 0);
            // Windows says it can be empty after all.
            if (count == 0) return true;
            if (count < 0 || count > LONGEST) return false;
            take(clock, count);
            if (reader.call(RELEASE_BUFFER, count) < 0) return false;
        }
    }

    private void take(Clock clock, int count) {
        if (samples.length < count * 2) samples = new float[count * 2];
        long from = data.get(ADDRESS, 0).address(), now = System.nanoTime();
        int said = flags.get(JAVA_INT, 0);
        if ((said & SILENT) != 0 || from == 0) Arrays.fill(samples, 0, count * 2, 0);
        else MemorySegment.copy(MEMORY, JAVA_FLOAT_UNALIGNED, from, samples, 0, count * 2);
        // Some microphones give times that are far off. Then it was heard just now.
        long nanos = clock.at(time.get(JAVA_LONG, 0)), age = now - nanos;
        boolean sure = (said & WRONG_TIME) == 0 && age < OLDEST && age > -NEWEST;
        voice.add(sure ? nanos : now - Mix.nanos(count), sure, samples, count);
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        if (reader != null) {
            client.call(STOP);
            reader.close();
        }
        client.close();
        arena.close();
    }
}
