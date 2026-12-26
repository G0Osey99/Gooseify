package dev.gooseify.client.apps;

import java.util.Arrays;

/**
 * Puts what an app's processes play on one timeline, so it's heard as the one app it is, and passes it on in even pieces. Times wobble a little and no
 * sound card runs at exactly 48 kHz, so a voice goes on where it stopped and is brought back into step a frame at a time, which nobody hears.
 * One thread adds, another passes on, and however long the listener takes, it never holds up the first.
 */
final class Mix {
    static final int RATE = 48_000;
    /** In frames. How long a sound is held back so that those of the other processes can join it. */
    private static final int WAIT = RATE / 10;
    /** How far out of step a voice may be, and from where on that's no wobble but a hole. The last is for a clock that can't be trusted. */
    private static final int WOBBLE = RATE / 1000, HOLE = RATE / 200, UNSURE = RATE / 10;
    /** How much there's room for until the listener has time, and how much it gets at once. */
    private static final int ROOM = RATE * 4, PIECE = RATE / 50;

    /** One process, or the microphone. */
    final class Voice {
        private boolean placed;
        private long next;

        /** @param sure whether the time comes from the sound itself, not from when it was read */
        void add(long nanos, boolean sure, float[] samples, int frames) {
            synchronized (Mix.this) {
                if (!started) {
                    started = true;
                    start = nanos;
                }
                long at = frame(nanos - start), off = at - next;
                int from = 0;
                if (!placed || Math.abs(off) > (sure ? HOLE : UNSURE)) next = at;
                else if (sure && off > WOBBLE) put(samples, 0, 1, next++);
                else if (sure && off < -WOBBLE) from = 1;
                placed = true;
                put(samples, from, frames - from, next);
                next += frames - from;
            }
        }
    }

    private final AppSounds.Listener listener;
    private final float[] ring = new float[ROOM * 2];
    private final short[] piece = new short[PIECE * 2];
    private boolean started;
    /** When frame 0 was. The others are counted from there: which is the next to pass on, and where all there is ends. */
    private long start, sent, end;

    Mix(AppSounds.Listener listener) {
        this.listener = listener;
    }

    /** Which frame is so long after the first. */
    static long frame(long nanos) {
        return Math.floorDiv(nanos * 6 + 62_500, 125_000);
    }

    static long nanos(long frame) {
        return frame * 125_000 / 6;
    }

    private void put(float[] samples, int from, int frames, long at) {
        int late = Math.clamp(sent - at, 0, frames);
        from += late;
        frames -= late;
        at += late;
        if (frames == 0) return;
        // It was quiet in between. If that's not worth telling, or there's still something to pass on, it's heard as silence.
        if (at > end + WAIT && sent == end) sent = end = at;
        if (at + frames > sent + ROOM) drop(at + frames - ROOM);
        for (int i = 0, to = (int) (at % ROOM) * 2; i < frames * 2; i++, to = to + 1 == ring.length ? 0 : to + 1) ring[to] += samples[from * 2 + i];
        end = Math.max(end, at + frames);
    }

    /** Forgets what the listener was too slow for. What follows still has its right time. */
    private void drop(long until) {
        for (; sent < Math.min(until, end); sent++) ring[(int) (sent % ROOM) * 2] = ring[(int) (sent % ROOM) * 2 + 1] = 0;
        sent = Math.max(sent, until);
        end = Math.max(end, sent);
    }

    /** Passes on what every process has added to by now. */
    void sendUntil(long nanos) {
        long until;
        synchronized (this) {
            if (!started) return;
            until = frame(nanos - start) - WAIT;
        }
        send(until);
    }

    void sendAll() {
        send(Long.MAX_VALUE);
    }

    private void send(long until) {
        while (true) {
            int frames;
            long nanos;
            synchronized (this) {
                int from = (int) (sent % ROOM);
                frames = (int) Math.min(Math.min(PIECE, ROOM - from), Math.min(until, end) - sent);
                if (frames <= 0) return;
                for (int i = 0; i < frames * 2; i++) piece[i] = sample(ring[from * 2 + i]);
                Arrays.fill(ring, from * 2, (from + frames) * 2, 0);
                nanos = start + nanos(sent);
                sent += frames;
            }
            listener.heard(nanos, piece, frames);
        }
    }

    static short sample(float value) {
        return (short) Math.clamp(Math.round(value * 32768), Short.MIN_VALUE, Short.MAX_VALUE);
    }
}
