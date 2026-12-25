package dev.gooseify.client.video;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Encodes pictures as H.264. Threads take a row of macroblocks each, from the top and frame after frame: a row can be coded once the one above it is
 * two macroblocks ahead and the frame before has got some rows further down. So all of them stay busy with only a few frames in memory.
 */
final class VideoEncoder {
    interface Sink {
        /** Gets each encoded frame in turn. */
        void frame(byte[] unit, boolean key) throws IOException;

        /** Sees each frame as the decoder will have it, before others may write over it. */
        default void rebuilt(Frame f) {
        }
    }

    /** Frames being coded or referred to at a time, and pictures waiting. */
    private static final int FRAMES = 5 + Frame.REFS, WAITING = 3;

    final byte[] sequence, picture;
    private final int width, height, mw, mh, interval;
    private final Sink sink;
    private final List<Thread> threads = new ArrayList<>();
    private final ArrayDeque<Source> spare = new ArrayDeque<>(), waiting = new ArrayDeque<>();
    private final ArrayDeque<Frame> free = new ArrayDeque<>(), unwritten = new ArrayDeque<>();
    private final List<Frame> all = new ArrayList<>();
    private final RateControl rate;
    private final Map<Integer, byte[]> written = new HashMap<>();
    private Frame now;
    /** The frames that the next one may refer to, the latest first. */
    private final ArrayDeque<Frame> recent = new ArrayDeque<>();
    private int row, sources, started, since, keys, sent, coded;
    private boolean finishing;
    private Throwable failure;
    private byte[] stateKey, stateNext;

    VideoEncoder(int width, int height, int fps, int workers, Sink sink) {
        this.width = width;
        this.height = height;
        this.sink = sink;
        mw = width + 15 >> 4;
        mh = height + 15 >> 4;
        interval = Math.min(2 * fps, 250);
        rate = new RateControl(width, height, fps);
        sequence = Headers.sequence(width, height, fps, Headers.level(mw, mh, fps, RateControl.kbits(width, height, fps)), Frame.REFS);
        picture = Headers.picture(Frame.REFS);
        for (int i = 0; i < workers; i++) {
            Thread t = new Thread(this::work, "Clip encoder " + (i + 1));
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            try {
                t.start();
            } catch (OutOfMemoryError e) {
                stop();
                throw e;
            }
            threads.add(t);
        }
    }

    /** A picture to fill in; waits while the encoder is behind. */
    synchronized Source blank() throws IOException {
        while (failure == null && spare.isEmpty() && sources == WAITING) pause();
        check();
        if (!spare.isEmpty()) return spare.pop();
        sources++;
        return new Source(width, height);
    }

    synchronized void add(Source s) throws IOException {
        check();
        waiting.add(s);
        notifyAll();
    }

    /** Waits until all is encoded and handed on. A frame may be handed on before its last rows are smoothed, so it waits for both. */
    void finish() throws IOException {
        synchronized (this) {
            finishing = true;
            notifyAll();
            while (failure == null && Math.min(sent, coded) < started + waiting.size()) pause();
            check();
        }
        stop();
    }

    private void pause() throws IOException {
        try {
            wait();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        }
    }

    private void check() throws IOException {
        if (failure != null) throw new IOException("The video couldn't be encoded", failure);
    }

    /** Ends the threads, whatever they're doing, and waits until they have. */
    void stop() {
        fail(new Progress.Stopped());
        boolean interrupted = false;
        for (Thread t : threads) {
            while (t.isAlive() && t != Thread.currentThread()) {
                try {
                    t.join();
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }

    private synchronized void fail(Throwable why) {
        if (failure == null) failure = why;
        for (Frame f : all) f.progress.stop();
        notifyAll();
    }

    // ---- What the threads do ----

    private record Job(Frame frame, int row) {
    }

    private void work() {
        try {
            Coder coder = new Coder();
            SliceWriter writer = null;
            short[][] wide = new short[6][mw * 16 + 2 * Frame.PAD];
            short[] sums = new short[mw * 16 + 2 * Frame.PAD];
            Bits head = new Bits(64);
            for (Job job = next(); job != null; job = next()) {
                if (job.row >= 0) code(coder, job.frame, job.row, wide, sums);
                else write(writer == null ? writer = new SliceWriter() : writer, job.frame, head);
            }
        } catch (Progress.Stopped e) {
            // Someone else says why.
        } catch (Throwable e) {
            fail(e);
        }
    }

    private synchronized Job next() throws InterruptedException {
        while (true) {
            if (failure != null) return null;
            if (now != null) {
                Job job = new Job(now, row++);
                if (row == mh) {
                    unwritten.add(now);
                    now = null;
                }
                return job;
            }
            boolean can = !waiting.isEmpty() && (!free.isEmpty() || all.size() < FRAMES);
            // A frame that's all coded is written first; one that isn't only when there's nothing else to do.
            if (!unwritten.isEmpty() && (!can || unwritten.peek().rowsDone)) return new Job(unwritten.poll(), -1);
            if (can) start(waiting.poll());
            else wait();
        }
    }

    private void start(Source s) {
        Frame f = free.poll();
        if (f == null) all.add(f = new Frame(mw, mh));
        f.progress.reset();
        f.rowsDone = false;
        f.source = s;
        f.number = started++;
        f.key = recent.isEmpty() || since == interval;
        if (f.key) {
            since = 0;
            keys++;
            while (!recent.isEmpty()) release(recent.poll());
        }
        f.since = since++;
        f.keys = keys;
        f.refs = recent.toArray(Frame[]::new);
        f.base = rate.step(f.number, f.key);
        byte[] states = f.key ? stateKey : stateNext;
        if (states == null) Cabac.start(states = new byte[Cabac.CONTEXTS], f.key, f.base);
        Rounding.prices(states, f.prices);
        // One for being coded, one for being written, and one for later frames to refer to.
        f.holds = 3;
        for (Frame r : f.refs) r.holds++;
        recent.addFirst(f);
        if (recent.size() > Frame.REFS) release(recent.pollLast());
        now = f;
        row = 0;
    }

    private void release(Frame f) {
        if (--f.holds > 0) return;
        f.refs = null;
        free.add(f);
        notifyAll();
    }

    private void code(Coder coder, Frame f, int my, short[][] wide, short[] sums) {
        for (Frame r : f.refs) r.progress.awaitRows(Math.min(mh, my + Motion.ROWS_AHEAD));
        int ahead = 0;
        for (int mx = 0; mx < mw; mx++) {
            int need = Math.min(mx + 2, mw);
            if (my > 0 && ahead < need) ahead = f.progress.await(my - 1, need);
            coder.code(f, mx, my, Math.clamp(f.base + Contrast.offset(f.source, mx, my), 8, 51));
            if ((mx & 3) == 3 || mx == mw - 1) f.progress.reach(my, mx + 1);
        }
        f.progress.awaitRows(my);
        f.settle(my);
        Deblock.row(f, my);
        f.finish(my, wide, sums);
        f.progress.rows(my + 1);
        if (my == mh - 1) {
            sink.rebuilt(f);
            synchronized (this) {
                f.rowsDone = true;
                coded++;
                spare.push(f.source);
                f.source = null;
                for (Frame r : f.refs) release(r);
                release(f);
                notifyAll();
            }
        }
    }

    private void write(SliceWriter writer, Frame f, Bits head) throws IOException {
        Headers.slice(head, f.key, f.since, f.keys, f.base, f.refs.length, Frame.REFS);
        writer.write(f, head.bytes, head.size);
        byte[] unit = Headers.wrap(f.key ? 0x65 : 0x61, writer.out.bytes, writer.out.size);
        synchronized (written) {
            written.put(f.number, unit);
        }
        int number = f.number, qp = f.base;
        boolean key = f.key;
        synchronized (this) {
            rate.wrote(number, key, qp, unit.length * 8L);
            if (key) stateKey = writer.out.state.clone();
            else stateNext = writer.out.state.clone();
            release(f);
        }
        send();
    }

    /** Hands on the frames that are ready and next in order. */
    private void send() throws IOException {
        synchronized (written) {
            for (byte[] unit = written.remove(sent); unit != null; unit = written.remove(sent)) {
                sink.frame(unit, (unit[0] & 31) == 5);
                sent++;
            }
        }
        synchronized (this) {
            notifyAll();
        }
    }
}
