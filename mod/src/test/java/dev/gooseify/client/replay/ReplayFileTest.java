package dev.gooseify.client.replay;

import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReplayFileTest {
    @TempDir
    Path folder;

    private static Records block(int first, int count) {
        Records records = new Records(16);
        for (int i = 0; i < count; i++) records.add(i == 0 ? 0 : 10, 5, Unpooled.wrappedBuffer(new byte[]{(byte) (first + i), 1, 2}));
        return records;
    }

    /** Two blocks of a hundred records, ten milliseconds apart. */
    private Path write() throws IOException {
        Path path = folder.resolve("one" + ReplayFile.EXTENSION);
        ReplayInfo info = new ReplayInfo();
        info.game = "Bed Wars Solo";
        info.map = "Lighthouse";
        try (ReplayFile file = ReplayFile.create(path, info)) {
            Records first = block(0, 100), second = block(100, 100);
            file.add(first.bytes, first.length, 0, 990);
            file.add(second.bytes, second.length, 1000, 1990);
        }
        return path;
    }

    @Test
    void whatIsWrittenIsRead() throws IOException {
        try (ReplayFile file = ReplayFile.open(write())) {
            assertEquals(2, file.blocks().size());
            Track track = new Track(file);
            Track.Spot spot = null;
            for (int i = 0; i < 200; i++) {
                assertTrue(track.next());
                assertEquals(i * 10, track.time());
                assertEquals(5, track.type());
                assertEquals((byte) i, track.bytes()[track.from()]);
                assertEquals(3, track.size());
                if (i == 40) spot = track.before();
            }
            assertFalse(track.next());
            track.to(spot);
            assertTrue(track.next());
            assertEquals(400, track.time());
            assertEquals(40, track.bytes()[track.from()]);
        }
    }

    /** A world too large for one block is written as several, which all happen at the start. */
    @Test
    void aWorldInPartsIsReadInOrder() throws Exception {
        Path path = folder.resolve("large" + ReplayFile.EXTENSION);
        Recording recording = new Recording(path, true);
        recording.add(6, Unpooled.wrappedBuffer(new byte[]{100}));
        recording.begin(List.of(part(0), part(1), part(2)));
        CountDownLatch written = new CountDownLatch(1);
        recording.end(true, written::countDown);
        assertTrue(written.await(10, TimeUnit.SECONDS));
        assertFalse(recording.failed);
        try (ReplayFile file = ReplayFile.open(path)) {
            assertEquals(4, file.blocks().size());
            Track track = new Track(file);
            Track.Spot spot = null;
            for (int i = 0; i < 6; i++) {
                assertTrue(track.next());
                assertEquals(0, track.time());
                assertEquals(i, track.bytes()[track.from()]);
                if (i == 3) spot = track.before();
            }
            assertTrue(track.next());
            assertEquals(6, track.type());
            assertFalse(track.next());
            track.to(spot);
            assertTrue(track.next());
            assertEquals(3, track.bytes()[track.from()]);
        }
    }

    private static Records part(int number) {
        Records part = new Records(16);
        for (int i = 0; i < 2; i++) part.add(0, 5, Unpooled.wrappedBuffer(new byte[]{(byte) (number * 2 + i)}));
        return part;
    }

    @Test
    void theFirstPageCanBeChanged() throws IOException {
        Path path = write();
        ReplayInfo info = ReplayFile.info(path);
        assertEquals("Bed Wars Solo on Lighthouse", info.title());
        info.name = "The comeback";
        info.kept = true;
        for (int i = 0; i < 100; i++) info.marks.add(new ReplayInfo.Mark(i, "Final kill"));
        info.path.add(new CameraPath.Point(500, 1, 2, 3, 4, 5, 70));
        ReplayFile.info(path, info);
        ReplayInfo again = ReplayFile.info(path);
        assertEquals("The comeback", again.title());
        assertTrue(again.kept);
        assertEquals(info.marks, again.marks);
        assertEquals(info.path, again.path);
        try (ReplayFile file = ReplayFile.open(path)) {
            Records first = block(0, 100);
            assertArrayEquals(Arrays.copyOf(first.bytes, first.length), Arrays.copyOf(file.read(file.blocks().getFirst()), first.length));
        }
    }

    /** As when the power goes while it's being written. */
    @Test
    void aFileThatEndsTooSoonKeepsWhatItHas() throws IOException {
        Path path = write();
        byte[] all = Files.readAllBytes(path);
        Files.write(path, Arrays.copyOf(all, all.length - 10));
        try (ReplayFile file = ReplayFile.open(path)) {
            assertEquals(1, file.blocks().size());
        }
    }

    @Test
    void somethingElseIsNotAReplay() throws IOException {
        Path path = folder.resolve("no" + ReplayFile.EXTENSION);
        Files.write(path, "Not a replay at all".getBytes());
        assertThrows(IOException.class, () -> ReplayFile.open(path));
        Files.write(path, new byte[0]);
        assertThrows(IOException.class, () -> ReplayFile.info(path));
    }
}
