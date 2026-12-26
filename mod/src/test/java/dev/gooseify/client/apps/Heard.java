package dev.gooseify.client.apps;

import java.util.Arrays;

/** Keeps what was heard, and measures it. */
final class Heard implements AppSounds.Listener {
    private static final int MOST = Mix.RATE * 120;

    private final float[] samples = new float[MOST];
    private long begin, next;
    private int frames;
    /** How often something didn't go on where the last part ended. */
    int pauses;

    @Override
    public synchronized void heard(long nanos, short[] from, int count) {
        if (frames == 0) begin = nanos;
        else if (Math.abs(nanos - next) > 1) pauses++;
        next = nanos + Mix.nanos(count);
        int at = (int) Mix.frame(nanos - begin);
        for (int i = 0; i < count; i++) samples[at + i] = (from[i * 2] + from[i * 2 + 1]) / 65536f;
        frames = at + count;
    }

    synchronized double seconds() {
        return frames / (double) Mix.RATE;
    }

    private synchronized float[] part(long from, double seconds) {
        int at = (int) Mix.frame(from - begin), length = (int) (seconds * Mix.RATE);
        if (at < 0 || at + length > frames) throw new AssertionError("Only heard " + frames + " frames, not " + length + " from " + at);
        return Arrays.copyOfRange(samples, at, at + length);
    }

    /** How loud a tone is, 1 being the loudest there can be. Its neighbours don't count, thanks to a window. */
    double level(double hertz, long from, double seconds) {
        double[] wave = wave(hertz, from, seconds);
        return Math.hypot(wave[0], wave[1]);
    }

    /** How far through its wave a tone is at a moment, from 0 to 1. */
    double phase(double hertz, long from, double seconds) {
        double[] wave = wave(hertz, from, seconds);
        double phase = (Math.atan2(wave[0], wave[1]) / (2 * Math.PI) + 1) % 1;
        // The part began at a whole frame.
        long off = from - begin - Mix.nanos(Mix.frame(from - begin));
        return ((phase + off * 1e-9 * hertz) % 1 + 1) % 1;
    }

    private double[] wave(double hertz, long from, double seconds) {
        float[] part = part(from, seconds);
        double cos = 0, sin = 0, all = 0;
        for (int i = 0; i < part.length; i++) {
            double window = 0.5 - 0.5 * Math.cos(2 * Math.PI * (i + 0.5) / part.length), angle = 2 * Math.PI * hertz * i / Mix.RATE;
            cos += part[i] * window * Math.cos(angle);
            sin += part[i] * window * Math.sin(angle);
            all += window;
        }
        return new double[]{2 * cos / all, 2 * sin / all};
    }

    /** When it first got louder than so much after a moment. */
    synchronized long begins(long after, double loud) {
        for (int i = (int) Math.max(0, Mix.frame(after - begin)); i < frames; i++) if (Math.abs(samples[i]) > loud) return begin + Mix.nanos(i);
        throw new AssertionError("Only silence");
    }

    synchronized long ended() {
        return next;
    }
}
