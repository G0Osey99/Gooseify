package dev.gooseify.client.video;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Reads back what {@link AacEncoder} wrote, and nothing else. The packets may come from someone else's file, so everything in them is checked. One
 * decoder is for one track, and for one thread at a time.
 */
public final class AacDecoder {
    /** Samples for each ear in one packet. */
    public static final int FRAME = AacEncoder.FRAME;
    /** The length of a short window, and the most bands there are in a group. */
    private static final int EIGHTH = FRAME / 8, BANDS = AacEncoder.LONG.length - 1;
    /** What a level stands for before it's scaled, its power of 4/3, and by how much each scale factor makes it louder. */
    private static final double[] SIZE = new double[8192], SCALE = new double[256];
    /** The books for the spectrum, at their number, and the one for steps between scale factors. */
    private static final Lookup[] BOOKS = new Lookup[AacBooks.ESCAPE + 1];
    private static final Lookup STEPS;
    /** How a long window fades next to short ones: only as long as those do. */
    private static final double[] STEEP = new double[FRAME];

    static {
        for (int i = 0; i < SIZE.length; i++) SIZE[i] = Math.cbrt(i) * i;
        for (int i = 0; i < SCALE.length; i++) SCALE[i] = Math.pow(2, (i - 100) / 4.0);
        for (int i = 1; i < BOOKS.length; i++) BOOKS[i] = new Lookup(AacBooks.of(i), i);
        STEPS = new Lookup(AacBooks.SCALE, 0);
        System.arraycopy(AacEncoder.SHORT_SINE, 0, STEEP, 448, EIGHTH);
        Arrays.fill(STEEP, 576, FRAME, 1);
    }

    private final Back whole = new Back(FRAME), eighth = new Back(EIGHTH);
    private final Channel left = new Channel(), right = new Channel();
    /** The packet, with room behind it to always read eight bytes at once. */
    private final ByteBuffer data = ByteBuffer.allocate(AacEncoder.LIMIT / 8 + Long.BYTES);
    /** Where the next bit is, and the end of them. */
    private int at, end;

    private int kind;
    /** How many groups of windows there are, how many windows are in each, and how many bands of each group there are. */
    private int count, used;
    private final int[] groups = new int[8];
    private int[] bands;
    /** Which bands hold middle and side, {@link #BANDS} for each group. */
    private final boolean[] middle = new boolean[8 * BANDS];
    /** The sound of one packet for one ear: the first half goes out now, the second with the next packet. */
    private final double[] sound = new double[2 * FRAME];

    /**
     * Decodes the next packet: {@link #FRAME} samples for each ear, interleaved, left first. Like in every AAC decoder, what comes out is the packet
     * before (overlap). A packet that can't be ours is refused, and the next one goes on as after {@link #reset}.
     */
    public void decode(byte[] packet, int from, int length, short[] out) throws IOException {
        if (out.length < 2 * FRAME) throw new IllegalArgumentException("There's no room for the sound");
        try {
            open(packet, from, length);
            read();
        } catch (IOException e) {
            reset();
            throw e;
        }
        left.play(out, 0);
        right.play(out, 1);
    }

    /** After a jump: forgets the last packet. */
    public void reset() {
        Arrays.fill(left.tail, 0);
        Arrays.fill(right.tail, 0);
    }

    // ---- Bits ----

    private void open(byte[] packet, int from, int length) throws IOException {
        if (from < 0 || length < 0 || length > packet.length - from) throw new IOException("The packet isn't all there");
        if (length * 8L > AacEncoder.LIMIT) throw new IOException("The packet is too long");
        data.put(0, packet, from, length);
        at = 0;
        end = length * 8;
    }

    /** The next 57 bits at least, from the top. Behind the end there may be some of an earlier packet, but {@link #skip} lets nobody use them. */
    private long ahead() {
        return data.getLong(at >> 3) << (at & 7);
    }

    private void skip(int count) throws IOException {
        at += count;
        if (at > end) throw new IOException("The packet stops too early");
    }

    private int bits(int count) throws IOException {
        int value = (int) (ahead() >>> 1 >>> 63 - count);
        skip(count);
        return value;
    }

    private void expect(int count, int value) throws IOException {
        if (bits(count) != value) throw new IOException("This isn't from our encoder");
    }

    /** The number of the next code in a book. */
    private int code(Lookup book) throws IOException {
        int found = book.find((int) (ahead() >>> 64 - Lookup.LONGEST));
        skip(found & 31);
        return found >> 5;
    }

    // ---- Reading (clause 4.4.2), in the order the encoder writes ----

    private void read() throws IOException {
        // A channel pair that shares its windows.
        expect(3, 1);
        expect(4, 0);
        expect(1, 1);
        expect(1, 0);
        kind = bits(2);
        expect(1, 0);
        layOut();
        pairs();
        left.read();
        right.read();
        expect(3, 7);
        if (end - at > 7) throw new IOException("There's something behind the sound");
        expect(end - at, 0);
        split();
    }

    private void layOut() throws IOException {
        boolean eight = kind == AacEncoder.EIGHT_SHORT;
        bands = eight ? AacEncoder.SHORT : AacEncoder.LONG;
        used = bits(eight ? 4 : 6);
        if (used >= bands.length) throw new IOException("There are no " + used + " bands");
        count = 1;
        groups[0] = 1;
        if (!eight) expect(1, 0);
        else for (int w = 1; w < 8; w++) {
            if (bits(1) == 0) groups[count++] = 0;
            groups[count - 1]++;
        }
    }

    private void pairs() throws IOException {
        int which = bits(2);
        if (which == 3) throw new IOException("Unknown kind of pair");
        for (int g = 0; g < count; g++) for (int b = 0; b < used; b++) middle[g * BANDS + b] = which == 2 || which == 1 && bits(1) == 1;
    }

    /** Turns middle and side back into left and right. */
    private void split() {
        for (int g = 0, w = 0; g < count; g++)
            for (int last = w + groups[g]; w < last; w++)
                for (int b = 0; b < used; b++) {
                    if (!middle[g * BANDS + b]) continue;
                    for (int k = w * EIGHTH + bands[b], to = w * EIGHTH + bands[b + 1]; k < to; k++) {
                        double m = left.x[k], s = right.x[k];
                        left.x[k] = m + s;
                        right.x[k] = m - s;
                    }
                }
    }

    private final class Channel {
        /** The spectrum, one short window after the other. */
        final double[] x = new double[FRAME];
        /** The second half of the last packet's sound. */
        final double[] tail = new double[FRAME];
        /** The book and the scale factor of each band, {@link #BANDS} for each group. */
        private final int[] books = new int[8 * BANDS], scale = new int[8 * BANDS];

        void read() throws IOException {
            int last = bits(8);
            for (int g = 0; g < count; g++) sections(g * BANDS);
            for (int g = 0; g < count; g++)
                for (int i = g * BANDS; i < g * BANDS + used; i++) {
                    if (books[i] == 0) continue;
                    last += code(STEPS) - 60;
                    if (last < 0 || last > 255) throw new IOException("Unknown scale factor");
                    scale[i] = last;
                }
            // No pulses, noise shaping or gain control.
            expect(3, 0);
            Arrays.fill(x, 0);
            // Within a group, a band of all its windows comes before the next band.
            for (int g = 0, first = 0; g < count; first += groups[g++])
                for (int b = 0; b < used; b++) {
                    int book = books[g * BANDS + b];
                    double by = SCALE[scale[g * BANDS + b]];
                    for (int w = first; w < first + groups[g]; w++) band(book, by, w * EIGHTH + bands[b], w * EIGHTH + bands[b + 1]);
                }
        }

        /** Which book each band of a group is in, as runs of the same. */
        private void sections(int from) throws IOException {
            int run = kind == AacEncoder.EIGHT_SHORT ? 3 : 5, escape = (1 << run) - 1;
            for (int b = 0; b < used; ) {
                int book = bits(4), length = 0, more;
                if (book > AacBooks.ESCAPE) throw new IOException("Unknown book");
                do length += more = bits(run); while (more == escape);
                if (length == 0 || length > used - b) throw new IOException("The bands don't add up");
                Arrays.fill(books, from + b, from + b + length, book);
                b += length;
            }
        }

        private void band(int number, double by, int from, int to) throws IOException {
            if (number == AacBooks.ESCAPE) loud(by, from, to);
            else if (number > 0) quiet(BOOKS[number], by, from, to);
        }

        private void quiet(Lookup book, double by, int from, int to) throws IOException {
            for (int k = from; k < to; k += book.group) {
                int first = code(book) * book.group;
                for (int i = 0; i < book.group; i++) {
                    double level = book.levels[first + i];
                    x[k + i] = book.signs && level != 0 && bits(1) == 1 ? -level * by : level * by;
                }
            }
        }

        /** In the last book a 16 says that the real level follows, behind both signs. */
        private void loud(double by, int from, int to) throws IOException {
            for (int k = from; k < to; k += 2) {
                int code = code(BOOKS[AacBooks.ESCAPE]), a = code / 17, b = code % 17;
                double one = a > 0 && bits(1) == 1 ? -by : by, two = b > 0 && bits(1) == 1 ? -by : by;
                x[k] = one * SIZE[a < 16 ? a : escaped()];
                x[k + 1] = two * SIZE[b < 16 ? b : escaped()];
            }
        }

        /** As many ones as the level has bits more than 5, a nought, and all but its highest. */
        private int escaped() throws IOException {
            int high = 4;
            while (bits(1) == 1) if (++high > 12) throw new IOException("A level is too high");
            return 1 << high | bits(high);
        }

        void play(short[] out, int ear) {
            Arrays.fill(sound, 0);
            // Without any bands it's silent, which most tracks are most of the time.
            if (used > 0) transform();
            for (int i = 0; i < FRAME; i++) {
                out[2 * i + ear] = (short) Math.clamp((long) Math.rint(tail[i] + sound[i]), -32768, 32767);
                tail[i] = sound[FRAME + i];
            }
        }

        private void transform() {
            double[] sine = AacEncoder.SINE, small = AacEncoder.SHORT_SINE;
            if (kind != AacEncoder.EIGHT_SHORT) whole.run(x, 0, 0, kind == AacEncoder.STOP ? STEEP : sine, kind == AacEncoder.START ? STEEP : sine);
            else for (int w = 0; w < 8; w++) eighth.run(x, w * EIGHTH, 448 + w * EIGHTH, small, small);
        }
    }

    /** The transform the other way: n frequencies in, 2n samples out, faded in and out. */
    private final class Back {
        private final int n;
        private final Mdct mdct;
        private final double[] in, turned;

        Back(int n) {
            this.n = n;
            mdct = new Mdct(n);
            in = new double[2 * n];
            turned = new double[n];
        }

        /** Adds to the sound at {@code to}. The fades are half a window long; the one at the end counts from there. */
        void run(double[] x, int from, int to, double[] start, double[] stop) {
            int half = n / 2;
            // The cosine transform in it is its own inverse. The folding before that leaves these two quarters as they are if the others are empty.
            for (int i = 0; i < half; i++) {
                in[i] = x[from + half + i];
                in[n + half + i] = -x[from + i];
            }
            mdct.run(in, turned, 0);
            for (int i = 0; i < half; i++) {
                double a = turned[half + i] / (2 * n), b = turned[i] / (2 * n);
                sound[to + i] += a * start[i];
                sound[to + n - 1 - i] -= a * start[n - 1 - i];
                sound[to + n + half - 1 - i] -= b * stop[half + i];
                sound[to + n + half + i] -= b * stop[half - 1 - i];
            }
        }
    }

    /** One of the books the other way round, from bits to values. In each of them any bits make a code. */
    private static final class Lookup {
        /** How long codes can be, and how long those are that are found at once. */
        static final int LONGEST = 19, QUICK = 10;
        /** For the next bits: the number of the code times 32, plus its length. 0 if it's a longer one. */
        private final int[] quick = new int[1 << QUICK];
        /** The longer codes, with noughts up to the longest and in order, and the same about them. */
        private final int[] codes, found;
        /** How many levels make one code, those of each code one after the other, and whether their signs come behind it. */
        final int group;
        final double[] levels;
        final boolean signs;

        /** Number 0 is for the book without levels. */
        Lookup(AacBooks.Book book, int number) {
            long[] longer = new long[book.code.length];
            for (int i = 0; i < longer.length; i++) {
                int length = book.length[i], entry = i << 5 | length;
                if (length > QUICK) longer[i] = (long) book.code[i] << LONGEST - length + 32 | entry;
                else Arrays.fill(quick, book.code[i] << QUICK - length, book.code[i] + 1 << QUICK - length, entry);
            }
            longer = Arrays.stream(longer).filter(l -> l != 0).sorted().toArray();
            codes = Arrays.stream(longer).mapToInt(l -> (int) (l >> 32)).toArray();
            found = Arrays.stream(longer).mapToInt(l -> (int) l).toArray();
            group = AacBooks.GROUP[number];
            signs = number == 3 || number == 4 || number > 6;
            levels = new double[book.code.length * group];
            int most = Math.min(AacBooks.MOST[number], 16), least = signs ? 0 : -most;
            for (int i = 0; i < book.code.length; i++)
                for (int k = group - 1, rest = i; k >= 0; k--, rest /= most - least + 1) {
                    int level = rest % (most - least + 1) + least;
                    levels[i * group + k] = level < 0 ? -SIZE[-level] : SIZE[level];
                }
        }

        int find(int next) {
            int entry = quick[next >> LONGEST - QUICK];
            if (entry != 0) return entry;
            int i = Arrays.binarySearch(codes, next);
            return found[i < 0 ? -i - 2 : i];
        }
    }
}
