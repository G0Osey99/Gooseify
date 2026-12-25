package dev.gooseify.client.video;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(20)
class VideoEncoderTest {
    /** What came out of an encoder, and what it thinks the frames look like. */
    private static final class Run implements VideoEncoder.Sink {
        final List<byte[]> units = new ArrayList<>();
        final List<Integer> keys = new ArrayList<>();
        final Map<Integer, byte[][]> built = new ConcurrentHashMap<>();
        final AtomicIntegerArray kinds = new AtomicIntegerArray(7);
        final AtomicIntegerArray references = new AtomicIntegerArray(Frame.REFS);
        final VideoEncoder encoder;

        Run(int w, int h, int fps, int threads, int frames, IntFunction<int[]> footage) throws IOException {
            encoder = new VideoEncoder(w, h, fps, threads, this);
            for (int i = 0; i < frames; i++) {
                Source s = encoder.blank();
                s.take(footage.apply(i));
                encoder.add(s);
            }
            encoder.finish();
        }

        @Override
        public void frame(byte[] unit, boolean key) {
            if (key) keys.add(units.size());
            units.add(unit);
        }

        @Override
        public void rebuilt(Frame f) {
            byte[] u = plane(f.u, f.cstart, f.cride, f.w / 2, f.h / 2), v = plane(f.v, f.cstart, f.cride, f.w / 2, f.h / 2);
            built.put(f.number, new byte[][]{plane(f.y, f.start, f.stride, f.w, f.h), u, v});
            for (byte k : f.kind) kinds.incrementAndGet(k);
            for (byte r : f.ref) if (r >= 0) references.incrementAndGet(r);
        }

        private static byte[] plane(byte[] from, int start, int stride, int w, int h) {
            byte[] out = new byte[w * h];
            for (int y = 0; y < h; y++) System.arraycopy(from, start + y * stride, out, y * w, w);
            return out;
        }

        /** Decodes it and compares every sample with what the encoder went by, as any difference would grow from frame to frame. */
        void check() {
            List<byte[][]> pictures = Mp4File.decode(encoder.sequence, encoder.picture, units);
            assertEquals(built.size(), pictures.size());
            for (int i = 0; i < pictures.size(); i++) for (int c = 0; c < 3; c++) assertArrayEquals(built.get(i)[c], pictures.get(i)[c], "Plane " + c + " of frame " + i);
        }
    }

    /** How near a picture is to its source, in dB. */
    private static double likeness(int[] argb, byte[][] built, int w, int h) {
        Source s = new Source(w, h);
        s.take(argb);
        double sum = 0;
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int d = (s.y[y * s.w + x] & 255) - (built[0][y * s.w + x] & 255);
                sum += d * d;
            }
        return 10 * Math.log10(255 * 255.0 * w * h / Math.max(sum, 1e-3));
    }

    @Test
    void decodesToExactlyWhatTheEncoderWentBy() throws IOException {
        Footage footage = new Footage(208, 144);
        Run run = new Run(208, 144, 15, 4, 70, footage::frame);
        run.check();
        for (int k = 0; k < 7; k++) assertTrue(run.kinds.get(k) > 0, "No macroblock was of kind " + k);
        assertTrue(run.references.get(1) > 0, "The frame before last was never used");
        assertEquals(List.of(0, 30, 60), run.keys);
        for (int i = 0; i < 70; i++) assertTrue(likeness(footage.frame(i), run.built.get(i), 208, 144) > 37, "Frame " + i + " is poor");
    }

    /** The rows a vector points at must be there already, though other threads are still at work on that frame. */
    @Test
    void looksOnlyAtRowsThatAreDone() {
        Source s = new Source(64, 1280);
        Frame f = new Frame(4, 80);
        Motion motion = new Motion();
        for (int part = 0; part <= 8; part += 8) {
            int from = 160 + part, size = 16 - part, down = 0;
            motion.aim(s, 0, from, 16, size, f, 0, 0, 16);
            while (motion.inside(0, down + 1)) down++;
            // Deblocking may still change three rows, and the samples in between take three more.
            assertTrue(from + Math.ceilDiv(down, 4) + size <= 160 + 16 * Motion.ROWS_AHEAD - 6, "A part at " + part + " may look " + down / 4.0 + " down");
        }
    }

    @Test
    void followsFastFlicks() throws IOException {
        Footage footage = new Footage(96, 1400);
        int[] tall = footage.frame(30);
        for (int speed : new int[]{60, -90, 118}) {
            Run run = new Run(96, 640, 60, 8, 16, i -> {
                int from = speed > 0 ? i * speed % 760 : 760 + i * speed % 760;
                return Arrays.copyOfRange(tall, from * 96, (from + 640) * 96);
            });
            run.check();
        }
    }

    @Test
    void takesAnyEvenSize() throws IOException {
        for (int[] size : new int[][]{{2, 2}, {16, 16}, {18, 34}, {34, 18}, {130, 50}}) {
            int w = size[0], h = size[1];
            Footage footage = new Footage(w, h);
            Run run = new Run(w, h, 60, 3, 12, footage::frame);
            run.check();
            assertTrue(likeness(footage.frame(11), run.built.get(11), w, h) > 33, w + "x" + h);
        }
    }

    @Test
    void keepsColours() throws IOException {
        // Red, green, blue, white, black, grey: as Y, Cb and Cr of BT.709 between 16 and 235 or 240.
        int[] colours = {0xffff0000, 0xff00ff00, 0xff0000ff, 0xffffffff, 0xff000000, 0xff808080};
        int[][] want = {{63, 102, 240}, {173, 42, 26}, {32, 240, 118}, {235, 128, 128}, {16, 128, 128}, {126, 128, 128}};
        int[] bars = new int[192 * 32];
        for (int i = 0; i < bars.length; i++) bars[i] = colours[i % 192 / 32];
        byte[][] built = new Run(192, 32, 30, 2, 3, i -> bars).built.get(2);
        for (int c = 0; c < colours.length; c++) {
            assertEquals(want[c][0], built[0][16 * 192 + c * 32 + 16] & 255, 1, "Y of " + c);
            assertEquals(want[c][1], built[1][8 * 96 + c * 16 + 8] & 255, 1, "Cb of " + c);
            assertEquals(want[c][2], built[2][8 * 96 + c * 16 + 8] & 255, 1, "Cr of " + c);
        }
    }

    @Test
    void takesLittleForAStillPicture() throws IOException {
        Footage footage = new Footage(208, 144);
        int[] still = footage.frame(3);
        Run run = new Run(208, 144, 60, 4, 30, i -> still);
        int later = 0;
        for (byte[] unit : run.units.subList(5, 30)) later += unit.length;
        assertTrue(later / 25 < run.units.getFirst().length / 50, later / 25 + " bytes a frame");
    }

    @Test
    void staysNearTheLimitWhenNothingCanBePredicted() throws IOException {
        Random random = new Random(1);
        int w = 320, h = 192, fps = 30;
        Run run = new Run(w, h, fps, 4, 90, i -> random.ints(w * h).map(v -> v | 0xff000000).toArray());
        long bytes = 0;
        for (byte[] unit : run.units.subList(30, 90)) bytes += unit.length;
        // Noise can't be had for less than the coarsest step takes.
        assertTrue(bytes * 8 / 2 / 1000 < 3.0 * RateControl.kbits(w, h, fps), bytes * 8 / 2 / 1000 + " kbit/s, against " + RateControl.kbits(w, h, fps));
    }

    @Test
    void tellsWhenAFrameCannotBeStored() throws IOException {
        IOException full = new IOException("The disk is full");
        VideoEncoder encoder = new VideoEncoder(64, 64, 60, 3, (unit, key) -> {
            throw full;
        });
        IOException seen = assertThrows(IOException.class, () -> {
            for (int i = 0; i < 100; i++) encoder.add(encoder.blank());
        });
        assertSame(full, seen.getCause());
        assertSame(full, assertThrows(IOException.class, encoder::finish).getCause());
        encoder.stop();
    }

    /** With more threads than rows, one is often still at the end of a frame when all the others are done with it. */
    @Test
    void keepsAFrameUntilTheLastThreadIsDoneWithIt() throws IOException {
        Footage footage = new Footage(64, 48);
        int[][] pictures = IntStream.range(0, 40).mapToObj(footage::frame).toArray(int[][]::new);
        for (int i = 0; i < 20; i++) new Run(64, 48, 5, 10, 40, k -> pictures[k]).check();
    }

    @Test
    void endsItsThreads() throws IOException {
        new Run(64, 64, 60, 3, 2, i -> new int[64 * 64]);
        assertTrue(Arrays.stream(Thread.getAllStackTraces().keySet().toArray(Thread[]::new)).noneMatch(t -> t.getName().startsWith("Clip encoder")));
    }
}
