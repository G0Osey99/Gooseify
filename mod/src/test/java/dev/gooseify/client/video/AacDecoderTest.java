package dev.gooseify.client.video;

import com.sun.management.ThreadMXBean;
import net.sourceforge.jaad.aac.Decoder;
import net.sourceforge.jaad.aac.SampleBuffer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class AacDecoderTest {
    private static final int SECOND = AacEncoder.RATE, BOTH = 2 * AacDecoder.FRAME;

    private interface Wave {
        double at(int i, boolean right);
    }

    private static short[] sound(int length, Wave wave) {
        short[] s = new short[length * 2];
        for (int i = 0; i < s.length; i++) s[i] = (short) Math.clamp(Math.round(wave.at(i / 2, i % 2 == 1)), -32768, 32767);
        return s;
    }

    /** Hits that die away, a different one on each side: with every kind of window, and silence at the end of each. */
    private static short[] hits() {
        return sound(SECOND, (i, r) -> (r ? 9000 : 20000) * Math.sin(i * (r ? 0.3 : 0.11)) * Math.exp(-(i % 9000) / 300.0));
    }

    private static short[] square() {
        return sound(SECOND, (i, r) -> i / (r ? 55 : 109) % 2 == 0 ? 32767 : -32768);
    }

    /** From 20 Hz to 18 kHz. */
    private static short[] sweep() {
        return sound(SECOND, (i, r) -> 10000 * Math.sin(2 * Math.PI * i / SECOND * (20 + 8990.0 * i / SECOND)));
    }

    private static short[] noise() {
        Random random = new Random(2);
        return sound(SECOND, (i, r) -> 4000 * random.nextGaussian());
    }

    /** Encodes sound the way a track is recorded: it comes in small pieces, and packets are taken as soon as there are any. */
    private static List<byte[]> packets(short[] s, AacEncoder encoder) {
        List<byte[]> packets = new ArrayList<>();
        for (int at = 0, n; at < s.length; at += n) {
            n = Math.min(960, s.length - at);
            encoder.add(Arrays.copyOfRange(s, at, at + n), n);
            for (byte[] p; (p = encoder.next()) != null; ) packets.add(p);
        }
        encoder.finish(encoder.samples());
        for (byte[] p; (p = encoder.next()) != null; ) packets.add(p);
        return packets;
    }

    private static List<byte[]> packets(short[] s) {
        return packets(s, new AacEncoder());
    }

    /** All that comes out, from the first packet on. */
    private static short[] decode(AacDecoder decoder, List<byte[]> packets) throws IOException {
        short[] all = new short[packets.size() * BOTH], out = new short[BOTH];
        for (int i = 0; i < packets.size(); i++) {
            decoder.decode(packets.get(i), 0, packets.get(i).length, out);
            System.arraycopy(out, 0, all, i * BOTH, BOTH);
        }
        return all;
    }

    /** How far the noise lies below the sound on one side, in dB. */
    private static double clean(short[] in, boolean right) throws IOException {
        short[] out = decode(new AacDecoder(), packets(in));
        double signal = 0, noise = 1;
        for (int i = right ? 1 : 0; i < in.length; i += 2) {
            double off = out[BOTH + i] - in[i];
            signal += (double) in[i] * in[i];
            noise += off * off;
        }
        return 10 * Math.log10(signal / noise);
    }

    private static void assertClean(double least, short[] in) throws IOException {
        for (boolean right : new boolean[]{false, true}) {
            double clean = clean(in, right);
            assertTrue(clean > least, "Only " + clean + " dB on the " + (right ? "right" : "left"));
        }
    }

    @Test
    void soundsLikeTheOriginal() throws IOException {
        assertClean(45, sound(SECOND, (i, r) -> 12000 * Math.sin(i * 0.0576)));
        assertClean(35, sound(SECOND, (i, r) -> 9000 * Math.sin(i * (r ? 0.31 : 0.05))));
        assertClean(40, sweep());
        assertClean(6, noise());
        assertClean(30, hits());
        // The corners of these don't fit into 16 bits once they're rounded off.
        assertClean(20, square());
    }

    @Test
    void keepsSilence() throws IOException {
        List<byte[]> packets = packets(new short[SECOND]);
        for (byte[] p : packets) assertTrue(AacEncoder.silent(p));
        for (short s : decode(new AacDecoder(), packets)) assertEquals(0, s);
        // One side alone stays on its side.
        short[] left = decode(new AacDecoder(), packets(sound(SECOND, (i, r) -> r ? 0 : 9000 * Math.sin(i * 0.05))));
        for (int i = 1; i < left.length; i += 2) assertEquals(0, left[i]);
    }

    /** What a recorder can go by to leave packets out. */
    @Test
    void knowsSilentPackets() throws IOException {
        List<byte[]> packets = packets(hits());
        byte[] silence = packets(new short[2]).getFirst();
        int silent = 0;
        for (byte[] p : packets) {
            // The second one lets the first sound to its end.
            short[] alone = decode(new AacDecoder(), List.of(p, silence));
            boolean nothing = Arrays.equals(alone, new short[2 * BOTH]);
            if (AacEncoder.silent(p)) silent++;
            assertTrue(nothing || !AacEncoder.silent(p), "There's sound in " + p.length + " bytes");
        }
        assertTrue(silent > 5 && silent < packets.size() / 2, silent + " silent ones");
        // The least there can be: one band of the quietest levels.
        assertFalse(AacEncoder.silent(made(1, 1, 1)));
    }

    @Test
    void agreesWithJaad() throws IOException {
        int kinds = 0, pairs = 0;
        for (short[] s : List.of(hits(), square(), sweep(), noise(), sound(SECOND, (i, r) -> 9000 * Math.sin(i * 0.05) + (r ? 900 : -900) * Math.sin(i * 0.4)))) {
            List<byte[]> packets = packets(s);
            short[] ours = decode(new AacDecoder(), packets), theirs = new short[BOTH];
            Decoder jaad = new Decoder(AacEncoder.CONFIG);
            SampleBuffer to = new SampleBuffer();
            to.setBigEndian(true);
            for (int i = 0; i < packets.size(); i++) {
                byte[] p = packets.get(i);
                int kind = p[1] >> 5 & 3;
                kinds |= 1 << kind;
                if (kind != AacEncoder.EIGHT_SHORT) pairs |= 1 << (p[2] >> 3 & 3);
                jaad.decodeFrame(p, to);
                ByteBuffer.wrap(to.getData()).asShortBuffer().get(theirs);
                for (int k = 0; k < BOTH; k++) assertEquals(theirs[k], ours[i * BOTH + k], 1, "Sample " + k + " of packet " + i);
            }
        }
        assertEquals(0b1111, kinds, "Not every kind of window was there");
        assertEquals(0b111, pairs, "Not every kind of pair was there");
    }

    @Test
    void joinsInAnywhere() throws IOException {
        List<byte[]> packets = packets(hits());
        short[] all = decode(new AacDecoder(), packets), out = new short[BOTH];
        AacDecoder decoder = new AacDecoder();
        for (int i = 0; i + 1 < packets.size(); i++) {
            decoder.reset();
            // Alone, a packet sounds the same whatever was played before.
            decoder.decode(packets.get(i), 0, packets.get(i).length, out);
            assertArrayEquals(decode(new AacDecoder(), packets.subList(i, i + 1)), out);
            decoder.decode(packets.get(i + 1), 0, packets.get(i + 1).length, out);
            assertArrayEquals(Arrays.copyOfRange(all, (i + 1) * BOTH, (i + 2) * BOTH), out, "After joining in at packet " + i);
        }
    }

    @Test
    void refusesWhatIsNotOurs() throws IOException {
        List<byte[]> packets = packets(hits());
        byte[] good = packets.get(3);
        AacDecoder decoder = new AacDecoder();
        short[] out = new short[BOTH];
        // Cut short anywhere, or with something behind it.
        for (int n = 0; n < good.length; n++) assertRefused(decoder, Arrays.copyOf(good, n), 0, n);
        assertRefused(decoder, Arrays.copyOf(good, good.length + 1), 0, good.length + 1);
        assertRefused(decoder, new byte[5000], 0, 5000);
        // Not in the array.
        int far = Integer.MAX_VALUE;
        for (int[] part : new int[][]{{-1, 10}, {0, -1}, {1, good.length}, {good.length + 1, 0}, {far, far}}) assertRefused(decoder, good, part[0], part[1]);
        // Another element, its number, windows of its own, the reserved bit, the other window and prediction.
        for (int bit : new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 11, 18}) {
            byte[] bad = good.clone();
            bad[bit / 8] ^= (byte) (0x80 >> bit % 8);
            assertRefused(decoder, bad, 0, bad.length);
        }
        // The next one goes on as after a jump, and in the middle of an array too.
        decoder.decode(packets.get(0), 0, packets.get(0).length, out);
        assertRefused(decoder, new byte[9], 0, 9);
        byte[] among = new byte[good.length + 20];
        System.arraycopy(good, 0, among, 7, good.length);
        decoder.decode(among, 7, good.length, out);
        assertArrayEquals(decode(new AacDecoder(), List.of(good)), out);
        assertThrows(IllegalArgumentException.class, () -> decoder.decode(good, 0, good.length, new short[BOTH - 1]));
    }

    private static void assertRefused(AacDecoder decoder, byte[] packet, int from, int length) {
        assertThrows(IOException.class, () -> decoder.decode(packet, from, length, new short[BOTH]), "From " + from + ", " + length + " bytes");
    }

    /** A packet as the encoder would hardly write one: a single level everywhere, and runs of bands in the last book, right or not. */
    private static byte[] made(int bands, int level, int... runs) {
        Bits out = new Bits(2048);
        out.put(12, 0b001_0000_1_0_00_0);
        out.put(6, bands);
        out.put(3, 0);
        int[] levels = new int[AacDecoder.FRAME];
        Arrays.fill(levels, level);
        for (int ear = 0; ear < 2; ear++) {
            out.put(8, 100);
            for (int run : runs) {
                out.put(4, AacBooks.ESCAPE);
                for (int left = run; left >= 0; left -= 31) out.put(5, Math.min(left, 31));
            }
            // Each band is as loud as the one before.
            for (int b = 0; b < bands; b++) out.put(1, 0);
            out.put(3, 0);
            AacBooks.write(out, levels, 0, bands < AacEncoder.LONG.length ? AacEncoder.LONG[bands] : 896, AacBooks.ESCAPE);
        }
        out.put(3, 7);
        out.align(0);
        return out.toBytes();
    }

    @Test
    void refusesWhatDoesNotAddUp() throws IOException {
        AacDecoder decoder = new AacDecoder();
        assertEquals(3 * BOTH, decode(decoder, List.of(made(46, 1, 46), made(46, 1, 31, 15), made(4, 8191, 4))).length);
        // More bands than there are, runs that are empty, too long or far too long, and a level that's too high.
        for (byte[] p : List.of(made(47, 1, 47), made(20, 1, 0, 20), made(20, 1, 21), made(20, 1, 600), made(4, 8192, 4))) assertRefused(decoder, p, 0, p.length);
        // As long as a packet may be, but it needs more than that.
        assertRefused(decoder, made(46, 8191, 46), 0, 1536);
    }

    @Test
    void survivesDamage() throws IOException {
        List<byte[]> packets = new ArrayList<>(packets(hits()));
        packets.addAll(packets(square()));
        packets.addAll(packets(noise()));
        short[] all = decode(new AacDecoder(), packets), out = new short[BOTH];
        AacDecoder decoder = new AacDecoder();
        Random random = new Random(7);
        int played = 0, refused = 0;
        for (int i = 0; i < 20_000; i++) {
            byte[] p = packets.get(random.nextInt(packets.size())).clone();
            int length = p.length;
            switch (i % 4) {
                case 0 -> random.nextBytes(p);
                // Behind a beginning that's right, so that it gets further.
                case 1 -> {
                    byte[] rest = new byte[p.length];
                    random.nextBytes(rest);
                    int keep = Math.min(p.length, 3 + random.nextInt(20));
                    System.arraycopy(rest, keep, p, keep, p.length - keep);
                }
                case 2 -> length = random.nextInt(length + 1);
                default -> p[random.nextInt(p.length)] ^= (byte) (1 << random.nextInt(8));
            }
            try {
                decoder.decode(p, 0, length, out);
                played++;
            } catch (IOException e) {
                refused++;
            }
        }
        assertTrue(played > 500 && refused > 10_000, played + " played and " + refused + " refused");
        // None of it is left.
        decoder.reset();
        assertArrayEquals(all, decode(decoder, packets));
    }

    @Test
    void leavesNoGarbage() throws IOException {
        List<byte[]> packets = packets(hits());
        AacDecoder decoder = new AacDecoder();
        short[] out = new short[BOTH];
        ThreadMXBean memory = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long before = 0;
        for (int round = 0; round < 20; round++) {
            if (round == 10) before = memory.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < packets.size(); i++) decoder.decode(packets.get(i), 0, packets.get(i).length, out);
        }
        long each = (memory.getCurrentThreadAllocatedBytes() - before) / (10L * packets.size());
        assertEquals(0, each, "Bytes for each packet");
    }

    /** Several minutes at once would be too much to keep, so a track is taken out as it's encoded. That may change nothing. */
    @Test
    void recordsATrack() {
        short[] s = Arrays.copyOf(hits(), 2 * 40_000);
        AacEncoder whole = new AacEncoder();
        whole.add(s, s.length);
        whole.finish(40_000);
        List<byte[]> packets = packets(s);
        assertEquals(41, packets.size());
        for (int i = 0; i < 41; i++) assertArrayEquals(whole.frames().get(i), packets.get(i));
        assertNull(new AacEncoder(64_000).next());
    }

    @Test
    void keepsToItsBitRate() throws IOException {
        // Many tones at once, which rise and fall like a voice.
        short[] voice = sound(4 * SECOND, (i, r) -> {
            double sum = 0;
            for (int k = 1; k < 25; k++) sum += Math.sin(k * (i * 0.02 + 4 * Math.sin(i * 0.0004))) / k;
            return 6000 * sum * Math.abs(Math.sin(i * 0.0001));
        });
        double least = 0;
        for (int rate : new int[]{32_000, 64_000, 128_000}) {
            List<byte[]> packets = packets(voice, new AacEncoder(rate));
            double bytes = packets.stream().mapToInt(p -> p.length).sum(), real = bytes * 8 / packets.size() * SECOND / AacDecoder.FRAME;
            assertTrue(real > least && real < 1.2 * rate, real + " bit/s instead of " + rate);
            least = real;
            for (byte[] p : packets) assertTrue(p.length * 8 <= 4 * rate * AacDecoder.FRAME / SECOND, "A packet of " + p.length + " bytes at " + rate);
            decode(new AacDecoder(), packets);
        }
        // This can't hide its noise in so little, and gets twice as much but no more.
        double bytes = packets(noise(), new AacEncoder(48_000)).stream().mapToInt(p -> p.length).average().orElseThrow();
        assertTrue(bytes * 8 * SECOND / AacDecoder.FRAME < 2 * 48_000, "Noise takes " + bytes + " bytes a packet");
        assertThrows(IllegalArgumentException.class, () -> new AacEncoder(31_999));
    }
}
