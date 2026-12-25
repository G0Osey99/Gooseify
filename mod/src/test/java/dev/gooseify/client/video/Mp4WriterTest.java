package dev.gooseify.client.video;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(20)
class Mp4WriterTest {
    @TempDir
    Path dir;

    private Mp4File write(int w, int h, int fps, int frames, int samples) throws IOException {
        Path file = dir.resolve("clip.mp4");
        Footage footage = new Footage(w, h);
        try (Mp4Writer m = new Mp4Writer(file, w, h, fps)) {
            for (int i = 0; i < frames; i++) m.frame(footage.frame(i));
            short[] s = new short[samples * 2];
            for (int i = 0; i < s.length; i++) s[i] = (short) (8000 * Math.sin(i / 2 * 0.05));
            if (samples > 0) m.sound(s, s.length);
        }
        assertEquals(List.of("clip.mp4"), files());
        return new Mp4File(file);
    }

    private List<String> files() throws IOException {
        try (var all = Files.list(dir)) {
            return all.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void putsTheIndexFirst() throws IOException {
        Mp4File f = write(96, 64, 30, 40, 64_000);
        assertEquals(List.of("ftyp", "moov", "mdat"), f.root.inside().stream().map(Mp4File.Box::type).toList());
        // Every byte of the samples is told of once.
        int bytes = 0;
        for (var t : List.of(f.video, f.sound)) for (var s : t.samples) bytes += s.limit();
        assertEquals(f.root.in("mdat").body().limit(), bytes);
        assertEquals(40, f.video.samples.size());
        assertEquals(40 / 30.0, f.video.lasts(), 1e-9);
        // The first frame is the only key frame.
        var keys = f.video.box.in("mdia/minf/stbl/stss");
        assertEquals(1, keys.u32(4));
        assertEquals(1, keys.u32(8));
        assertEquals(64_000, f.video.length);
        assertEquals(64_000, f.sound.length);
        assertEquals(1024, f.sound.start);
        assertEquals(64, f.sound.samples.size());
    }

    @Test
    void keepsSoundInTimeWithThePicture() throws IOException {
        Path file = dir.resolve("clip.mp4");
        int fps = 24, at = 13;
        try (Mp4Writer m = new Mp4Writer(file, 32, 32, fps)) {
            int[] picture = new int[32 * 32];
            short[] s = new short[2 * 48_000 / fps];
            for (int i = 0; i < 24; i++) {
                Arrays.fill(picture, i >= at ? 0xffffffff : 0xff000000);
                for (int k = 0; k < s.length; k++) s[k] = (short) (i >= at ? 16000 * Math.cos(k / 2 * 0.2) : 0);
                // Sound first, as either may run ahead.
                m.sound(s, s.length);
                m.frame(picture);
            }
        }
        Mp4File f = new Mp4File(file);
        List<byte[][]> pictures = f.pictures();
        int white = 0, loud = 0;
        while ((pictures.get(white)[0][0] & 255) < 128) white++;
        short[] heard = f.heard();
        while (Math.abs(heard[loud * 2]) < 8000) loud++;
        assertEquals(at, white);
        assertEquals(at * 2000, loud, 10);
    }

    @Test
    void makesSoundAsLongAsThePicture() throws IOException {
        for (int samples : new int[]{100, 47_999, 48_001, 200_000}) {
            Mp4File f = write(32, 32, 60, 60, samples);
            assertEquals(48_000, f.sound.length);
            assertEquals(48, f.sound.samples.size());
            short[] heard = f.heard();
            assertTrue(Math.abs(heard[2 * 31]) > 4000);
            if (samples == 100) assertEquals(0, heard[2 * 40_000]);
        }
    }

    @Test
    void doesWithoutSound() throws IOException {
        Mp4File f = write(50, 38, 60, 5, 0);
        assertNull(f.sound);
        assertNotNull(f.video);
        assertEquals(5, f.pictures().size());
        var head = f.video.box.in("tkhd").body();
        assertEquals(50, head.getInt(76) >> 16);
        assertEquals(38, head.getInt(80) >> 16);
    }

    @Test
    void doesWithOneFrame() throws IOException {
        Mp4File f = write(64, 64, 60, 1, 3000);
        assertEquals(1, f.pictures().size());
        assertEquals(800, f.sound.length);
    }

    @Test
    void leavesNoFileWithoutFrames() throws IOException {
        Mp4Writer m = new Mp4Writer(dir.resolve("clip.mp4"), 64, 64, 60);
        assertThrows(IOException.class, m::close);
        assertEquals(List.of(), files());
        m.close();
    }

    @Test
    void leavesNoFileWhenCancelled() throws IOException {
        Mp4Writer m = new Mp4Writer(dir.resolve("clip.mp4"), 64, 64, 60);
        m.frame(new int[64 * 64]);
        m.cancel();
        assertEquals(List.of(), files());
        assertThrows(IOException.class, () -> m.frame(new int[64 * 64]));
        assertThrows(IOException.class, () -> m.sound(new short[2], 2));
        m.close();
        m.cancel();
        assertEquals(List.of(), files());
    }

    @Test
    void freesWhoeverWaitsWhenCancelled() throws Exception {
        Mp4Writer m = new Mp4Writer(dir.resolve("clip.mp4"), 1280, 720, 60);
        AtomicReference<Throwable> seen = new AtomicReference<>();
        Thread t = new Thread(() -> {
            int[] picture = new Footage(1280, 720).frame(0);
            try {
                while (true) m.frame(picture);
            } catch (Throwable e) {
                seen.set(e);
            }
        });
        t.start();
        Thread.sleep(300);
        m.cancel();
        t.join(5000);
        assertTrue(seen.get() instanceof IOException);
        assertEquals(List.of(), files());
    }

    @Test
    void keepsAnOlderFileUntilTheNewOneIsWhole() throws IOException {
        Path file = dir.resolve("clip.mp4");
        Files.writeString(file, "old");
        Mp4Writer m = new Mp4Writer(file, 64, 64, 60);
        m.frame(new int[64 * 64]);
        assertEquals("old", Files.readString(file));
        m.close();
        assertEquals(1, new Mp4File(file).pictures().size());
        m.cancel();
        assertTrue(Files.exists(file));
    }

    @Test
    void tellsWhenThePartFileIsSpoilt() throws Exception {
        Mp4Writer m = new Mp4Writer(dir.resolve("clip.mp4"), 64, 64, 60);
        for (int i = 0; i < 20; i++) m.frame(new int[64 * 64]);
        // Long enough for some frames to be written.
        Thread.sleep(200);
        try (var part = FileChannel.open(dir.resolve("clip.mp4.part"), StandardOpenOption.WRITE)) {
            part.truncate(3);
        }
        assertThrows(IOException.class, m::close);
        assertEquals(List.of(), files());
    }

    @Test
    void refusesWhatItCannotWrite() {
        assertThrows(IllegalArgumentException.class, () -> new Mp4Writer(dir.resolve("a.mp4"), 63, 64, 60));
        assertThrows(IllegalArgumentException.class, () -> new Mp4Writer(dir.resolve("a.mp4"), 64, 64, 0));
        assertThrows(IllegalArgumentException.class, () -> {
            try (Mp4Writer m = new Mp4Writer(dir.resolve("a.mp4"), 64, 64, 60)) {
                m.frame(new int[5]);
            }
        });
    }
}
