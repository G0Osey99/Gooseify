package dev.gooseify.client.video;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Encodes 48 kHz stereo sound as AAC-LC (ISO/IEC 14496-3). Each frame gets the bits it needs to keep its noise from being heard, and mostly
 * some more: up to 234 kbit/s in a clip. {@link AacDecoder} reads it back.
 */
public final class AacEncoder {
    public static final int RATE = 48_000, FRAME = 1024;
    /** What a decoder needs to know first: AAC-LC, 48 kHz, two channels, frames of 1024. */
    static final byte[] CONFIG = {0x11, (byte) 0x90};
    /** The most a frame may take, in bits: 6144 for each channel. */
    static final int LIMIT = 2 * 6144;
    /** What one takes if that's enough to hide its noise: 5 kbit come to 234 kbit/s. */
    private static final int USUAL = 5000;
    /** Noise against what could be hidden: the least that's any use, and the steps it's tried in. */
    private static final double FINEST = 0.005, STEP = 1.5;
    /** The scale factor bands at 48 kHz, from JAAD's tables (public domain), up to 20 kHz: hardly anyone hears more. */
    static final int[] LONG = {0, 4, 8, 12, 16, 20, 24, 28, 32, 36, 40, 48, 56, 64, 72, 80, 88, 96, 108, 120, 132, 144, 160, 176, 196, 216, 240, 264, 292,
            320, 352, 384, 416, 448, 480, 512, 544, 576, 608, 640, 672, 704, 736, 768, 800, 832, 864};
    static final int[] SHORT = {0, 4, 8, 12, 16, 20, 28, 36, 44, 56, 68, 80, 96, 112};
    /** The kinds of frame. A start goes before short windows and a stop after them. */
    static final int ONLY_LONG = 0, START = 1, EIGHT_SHORT = 2, STOP = 3;
    /** By how much a sound must rise within 3 ms to be coded with short windows. */
    private static final double ATTACK = 10;
    static final double[] SINE = window(FRAME), SHORT_SINE = window(FRAME / 8);

    private final Mdct whole = new Mdct(FRAME), eighth = new Mdct(FRAME / 8);
    private final Hearing hearing = new Hearing(FRAME, LONG, RATE), shortHearing = new Hearing(FRAME / 8, SHORT, RATE);
    private final Channel[] channels = {new Channel(), new Channel()};
    private final List<byte[]> frames = new ArrayList<>();
    /** How many bits a frame may take while its noise stays hidden, and how many if it can't. */
    private final int usual, most;
    private final Bits out = new Bits(2048);
    private final double[] block = new double[2 * FRAME];
    private int filled;
    private long samples, taken;
    private boolean started, attackNow, wasShort;
    private double ease = 1;

    /** Where the bands of the frame being coded start, one group of windows after the other; the windows in each group; and bands in each. */
    private int[] bands = LONG;
    private int[] groups = {1};
    private int each, used;
    private boolean[] middle = new boolean[0];

    /** For a clip. */
    AacEncoder() {
        usual = USUAL;
        most = LIMIT;
    }

    /** Takes about so many bits a second, 32,000 or more. Sound that can't hide its noise in that takes up to twice as many. */
    public AacEncoder(int bitRate) {
        if (bitRate < 32_000) throw new IllegalArgumentException("Can't encode at " + bitRate + " bit/s");
        usual = (int) Math.min(LIMIT, (long) bitRate * FRAME / RATE);
        most = Math.min(LIMIT, 2 * usual);
    }

    /** Takes the next encoded frame out, or gives null if there's none yet. For sound that goes on for long, instead of {@link #frames}. */
    public byte[] next() {
        if (frames.isEmpty()) return null;
        taken++;
        return frames.removeFirst();
    }

    /** Whether there's nothing but silence in a frame. Without a single band it's shorter than any other can be. */
    public static boolean silent(byte[] frame) {
        return frame.length <= 7;
    }

    /** Encoded frames so far. The first one's sound is only complete with the second, so decoded sound starts a frame late. */
    List<byte[]> frames() {
        return frames;
    }

    /** How many it has been given, for each ear. */
    public long samples() {
        return samples;
    }

    /** Takes interleaved samples, left first. */
    public void add(short[] stereo, int length) {
        samples += length / 2;
        for (int i = 0; i + 1 < length; i += 2) put(stereo[i], stereo[i + 1]);
    }

    /** Makes it last for so many samples, with silence or by leaving off the end. */
    public void finish(long length) {
        while (samples < length) {
            samples++;
            put(0, 0);
        }
        int count = (int) ((length + FRAME - 1) / FRAME) + 1;
        while (taken + frames.size() < count) put(0, 0);
        frames.subList((int) Math.max(0, count - taken), frames.size()).clear();
    }

    private void put(double left, double right) {
        channels[0].in[2 * FRAME + filled] = left;
        channels[1].in[2 * FRAME + filled] = right;
        if (++filled < FRAME) return;
        filled = 0;
        boolean attackNext = channels[0].attack() | channels[1].attack();
        // The first block only fills the lookahead.
        if (started) frames.add(encode(attackNext));
        started = true;
        attackNow = attackNext;
        for (Channel c : channels) System.arraycopy(c.in, FRAME, c.in, 0, 2 * FRAME);
    }

    private static double[] window(int n) {
        double[] w = new double[n];
        for (int i = 0; i < n; i++) w[i] = Math.sin(Math.PI / 2 / n * (i + 0.5));
        return w;
    }

    private byte[] encode(boolean attackNext) {
        // There's no window that both stops and starts, so short ones go on instead.
        boolean now = attackNow || wasShort && attackNext;
        int kind = now ? EIGHT_SHORT : attackNext ? START : wasShort ? STOP : ONLY_LONG;
        wasShort = now;
        layOut(kind);
        for (Channel c : channels) c.transform(kind);
        pairUp();
        for (Channel c : channels) c.powers();
        // Bits to spare go into less noise than need be, as sites encode the sound once more. Mostly it's as much as the last time.
        byte[] frame = code(kind, ease);
        while (frame.length * 8 > room(kind, ease)) frame = code(kind, ease *= STEP);
        while (ease > FINEST) {
            byte[] finer = code(kind, ease / STEP);
            if (finer.length * 8 > room(kind, ease / STEP)) break;
            ease /= STEP;
            frame = finer;
        }
        return frame;
    }

    /** How many bits a frame may take. Short windows get twice as many, since a sudden sound needs them. */
    private int room(int kind, double ease) {
        int bits = ease < 1 ? usual : most;
        return kind == EIGHT_SHORT ? Math.min(LIMIT, 2 * bits) : bits;
    }

    private byte[] code(int kind, double ease) {
        for (Channel c : channels) c.quantise(ease);
        return write(kind);
    }

    /** Groups short windows that sound alike, as a group shares its scale factors, and works out where the bands then are. */
    private void layOut(int kind) {
        if (kind != EIGHT_SHORT) {
            bands = LONG;
            groups = new int[]{1};
            each = LONG.length - 1;
            return;
        }
        int[] sizes = new int[8];
        int count = 0;
        double low = 0, high = 0;
        for (int w = 0; w < 8; w++) {
            double loud = channels[0].rise[w] + channels[1].rise[w] + 1;
            if (w == 0 || Math.max(high, loud) > 3 * Math.min(low, loud)) {
                count++;
                low = high = loud;
            }
            low = Math.min(low, loud);
            high = Math.max(high, loud);
            sizes[count - 1]++;
        }
        groups = Arrays.copyOf(sizes, count);
        each = SHORT.length - 1;
        bands = new int[count * each + 1];
        for (int g = 0, i = 0, at = 0; g < count; g++)
            for (int b = 0; b < each; b++) {
                bands[i++] = at;
                at += (SHORT[b + 1] - SHORT[b]) * groups[g];
                bands[i] = at;
            }
    }

    /** Codes bands as middle and side where that takes less than left and right. */
    private void pairUp() {
        Channel l = channels[0], r = channels[1];
        middle = new boolean[bands.length - 1];
        for (int b = 0; b < middle.length; b++) {
            double both = Math.min(l.noise[b], r.noise[b]) / 2, apart = 0, paired = 0;
            for (int k = bands[b]; k < bands[b + 1]; k++) {
                double m = (l.x[k] + r.x[k]) / 2, s = (l.x[k] - r.x[k]) / 2;
                apart += Math.log((1 + l.x[k] * l.x[k] / l.noise[b] * (bands[b + 1] - bands[b])) * (1 + r.x[k] * r.x[k] / r.noise[b] * (bands[b + 1] - bands[b])));
                paired += Math.log((1 + m * m / both * (bands[b + 1] - bands[b])) * (1 + s * s / both * (bands[b + 1] - bands[b])));
            }
            if (paired >= apart) continue;
            middle[b] = true;
            for (int k = bands[b]; k < bands[b + 1]; k++) {
                double m = (l.x[k] + r.x[k]) / 2;
                r.x[k] = (l.x[k] - r.x[k]) / 2;
                l.x[k] = m;
            }
            l.noise[b] = r.noise[b] = both;
        }
    }

    // ---- Writing (clause 4.4.2) ----

    private byte[] write(int kind) {
        used = Math.max(channels[0].last(), channels[1].last());
        out.reset();
        // A channel pair that shares its windows.
        out.put(3, 1);
        out.put(4, 0);
        out.put(1, 1);
        out.put(1, 0);
        out.put(2, kind);
        out.put(1, 0);
        if (kind == EIGHT_SHORT) {
            out.put(4, used);
            grouping();
        } else {
            out.put(6, used);
            out.put(1, 0);
        }
        int some = 0, all = 0;
        for (int g = 0; g < groups.length; g++)
            for (int b = 0; b < used; b++) {
                all++;
                if (middle[g * each + b]) some++;
            }
        out.put(2, some == 0 ? 0 : some == all ? 2 : 1);
        if (some > 0 && some < all) for (int g = 0; g < groups.length; g++) for (int b = 0; b < used; b++) out.put(1, middle[g * each + b] ? 1 : 0);
        for (Channel c : channels) c.write(kind);
        out.put(3, 7);
        out.align(0);
        return out.toBytes();
    }

    /** One bit for each window after the first: whether it's in the same group as the one before. */
    private void grouping() {
        for (int g = 0; g < groups.length; g++) for (int i = 0; i < groups[g]; i++) if (g > 0 || i > 0) out.put(1, i > 0 ? 1 : 0);
    }

    private final class Channel {
        /** The block before, this one and the next. */
        final double[] in = new double[3 * FRAME];
        /** The spectrum in the order it's written, and its sizes to the power of 3/4. */
        final double[] x = new double[FRAME], p = new double[FRAME];
        final int[] q = new int[FRAME];
        double[] noise = new double[0];
        private final double[] before = new double[LONG.length - 1], windows = new double[FRAME], masks = new double[8 * SHORT.length];
        /** How loud the high part of the sound is in each eighth of this frame and the next, and in the last one of the frame before. */
        final double[] rise = new double[8], coming = new double[8];
        private int[] scale = new int[0], books = new int[0];
        private double calm;

        Channel() {
            Arrays.fill(before, Double.MAX_VALUE);
        }

        /** Whether something sets in within the next frame. Each eighth sits in the middle of one short window. */
        boolean attack() {
            System.arraycopy(coming, 0, rise, 0, 8);
            boolean found = false;
            for (int w = 0; w < 8; w++) {
                double sum = 0;
                for (int i = FRAME + 512 + w * 128, end = i + 128; i < end; i++) sum += (in[i] - in[i - 1]) * (in[i] - in[i - 1]);
                coming[w] = sum;
                if (sum > ATTACK * calm && sum > 128 * 400) found = true;
                calm = Math.max(sum, calm * 0.7);
            }
            return found;
        }

        void transform(int kind) {
            int count = bands.length - 1;
            noise = new double[count];
            if (kind == EIGHT_SHORT) {
                shortOnes();
                Arrays.fill(before, Double.MAX_VALUE);
            } else {
                for (int i = 0; i < FRAME; i++) {
                    block[i] = in[i] * (kind != STOP ? SINE[i] : i < 448 ? 0 : i < 576 ? SHORT_SINE[i - 448] : 1);
                    block[2 * FRAME - 1 - i] = in[2 * FRAME - 1 - i] * (kind != START ? SINE[i] : i < 448 ? 0 : i < 576 ? SHORT_SINE[i - 448] : 1);
                }
                whole.run(block, x, 0);
                hearing.mask(x, 0, noise, 0);
                // Noise spreads over the whole frame, also over what came before a sudden sound, so it may only grow slowly.
                for (int b = 0; b < count; b++) {
                    double real = noise[b];
                    noise[b] = Math.min(real, before[b] * 4);
                    before[b] = real;
                }
            }
        }

        private void shortOnes() {
            int n = FRAME / 8;
            for (int w = 0; w < 8; w++) {
                int from = 448 + w * n;
                for (int i = 0; i < n; i++) {
                    block[i] = in[from + i] * SHORT_SINE[i];
                    block[2 * n - 1 - i] = in[from + 2 * n - 1 - i] * SHORT_SINE[i];
                }
                eighth.run(block, windows, w * n);
                shortHearing.mask(windows, w * n, masks, w * each);
            }
            // Within a group, a band of all its windows comes before the next band.
            for (int g = 0, first = 0, at = 0; g < groups.length; first += groups[g++])
                for (int b = 0; b < each; b++) {
                    double least = Double.MAX_VALUE;
                    for (int w = first; w < first + groups[g]; w++) {
                        least = Math.min(least, masks[w * each + b]);
                        System.arraycopy(windows, w * n + SHORT[b], x, at, SHORT[b + 1] - SHORT[b]);
                        at += SHORT[b + 1] - SHORT[b];
                    }
                    noise[g * each + b] = least * groups[g];
                }
        }

        void powers() {
            for (int k = 0; k < bands[bands.length - 1]; k++) p[k] = Math.sqrt(Math.abs(x[k]) * Math.sqrt(Math.abs(x[k])));
        }

        /** Rounds the spectrum to levels, each band as coarsely as its noise may be loud. */
        void quantise(double ease) {
            int count = bands.length - 1, top = 0;
            scale = new int[count];
            books = new int[count];
            for (int b = 0; b < count; b++) {
                double may = noise[b] * ease, energy = 0, roots = 0;
                for (int k = bands[b]; k < bands[b + 1]; k++) {
                    energy += x[k] * x[k];
                    roots += Math.sqrt(Math.abs(x[k]));
                }
                if (energy <= may) {
                    Arrays.fill(q, bands[b], bands[b + 1], 0);
                    continue;
                }
                // A level's error is spread evenly over its step of 4/3 |x|^(1/4) 2^(3/16 (scale - 100)), the slope of the power of 4/3.
                int s = Math.clamp((int) Math.floor(100 + 8 / 3.0 * Math.log(may * 27 / 4 / roots) / Math.log(2)) + 1, 1, 255);
                while (!fits(b, s)) s++;
                while (round(b, s) > may && s > 1 && fits(b, s - 1)) s--;
                scale[b] = s;
                top = Math.max(top, s);
            }
            // Neighbours can't be more than 60 apart, so none may be that far from the top.
            for (int b = 0; b < count; b++) if (scale[b] > 0 && scale[b] < top - 60) round(b, scale[b] = top - 60);
        }

        private boolean fits(int b, int s) {
            double by = Math.pow(2, -3 / 16.0 * (s - 100));
            for (int k = bands[b]; k < bands[b + 1]; k++) if (p[k] * by > 8190) return false;
            return true;
        }

        /** Rounds one band and returns the noise that makes. */
        private double round(int b, int s) {
            double by = Math.pow(2, -3 / 16.0 * (s - 100)), back = Math.pow(2, (s - 100) / 4.0), sum = 0;
            for (int k = bands[b]; k < bands[b + 1]; k++) {
                // Less than a half, as smaller values are likelier.
                int level = Math.min((int) (p[k] * by + 0.4054), 8191);
                double error = Math.abs(x[k]) - Math.cbrt(level) * level * back;
                sum += error * error;
                q[k] = x[k] < 0 ? -level : level;
            }
            return sum;
        }

        /** How many bands of a group are needed, counting from the first. */
        int last() {
            for (int b = each - 1; b >= 0; b--) for (int g = 0; g < groups.length; g++) if (most(g * each + b) > 0) return b + 1;
            return 0;
        }

        private int most(int b) {
            int most = 0;
            for (int k = bands[b]; k < bands[b + 1]; k++) most = Math.max(most, Math.abs(q[k]));
            return most;
        }

        void write(int kind) {
            int run = kind == EIGHT_SHORT ? 3 : 5, first = -1;
            for (int g = 0; g < groups.length; g++) choose(g * each, 4 + run);
            for (int g = 0; g < groups.length && first < 0; g++) for (int b = g * each; b < g * each + used && first < 0; b++) if (scale[b] > 0) first = scale[b];
            out.put(8, Math.max(first, 0));
            for (int g = 0; g < groups.length; g++)
                for (int b = 0, next; b < used; b = next) {
                    int book = books[g * each + b], escape = (1 << run) - 1;
                    for (next = b + 1; next < used && books[g * each + next] == book; ) next++;
                    out.put(4, book);
                    int length = next - b;
                    for (; length >= escape; length -= escape) out.put(run, escape);
                    out.put(run, length);
                }
            int last = first;
            for (int g = 0; g < groups.length; g++)
                for (int b = g * each; b < g * each + used; b++) {
                    if (books[b] == 0) continue;
                    // An empty band may be in a book too, if that saves a change of books.
                    if (scale[b] == 0) scale[b] = last;
                    int step = scale[b] - last + 60;
                    out.put(AacBooks.SCALE.length[step], AacBooks.SCALE.code[step]);
                    last = scale[b];
                }
            // No pulses, noise shaping or gain control.
            out.put(3, 0);
            for (int g = 0; g < groups.length; g++)
                for (int b = g * each; b < g * each + used; b++) if (books[b] > 0) AacBooks.write(out, q, bands[b], bands[b + 1], books[b]);
        }

        /** Picks the books that take the fewest bits in all, as going from one to another costs some too. */
        private void choose(int from, int change) {
            int n = AacBooks.ESCAPE + 1;
            int[] cost = new int[n];
            byte[][] came = new byte[used][n];
            for (int i = 0; i < used; i++) {
                int b = from + i, most = most(b), best = 0;
                for (int k = 1; k < n; k++) if (cost[k] < cost[best]) best = k;
                int least = cost[best] + change;
                for (int k = 0; k < n; k++) {
                    boolean stay = i > 0 && cost[k] <= least;
                    came[i][k] = (byte) (stay ? k : best);
                    cost[k] = (stay ? cost[k] : least) + AacBooks.bits(q, bands[b], bands[b + 1], k, most);
                }
            }
            int k = 0;
            for (int i = 1; i < n; i++) if (cost[i] < cost[k]) k = i;
            for (int i = used - 1; i >= 0; i--) {
                books[from + i] = k;
                k = came[i][k];
            }
        }
    }
}
