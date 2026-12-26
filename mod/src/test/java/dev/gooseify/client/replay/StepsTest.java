package dev.gooseify.client.replay;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StepsTest {
    @TempDir
    Path folder;

    /** The ticks given to moves at these times. */
    private static int[] paced(int... times) {
        Pace pace = new Pace();
        int[] ticks = new int[times.length], ahead = new int[Pace.MOST];
        for (int i = 0; i < times.length; i++) {
            int count = 0;
            while (count < ahead.length && i + count < times.length && times[i + count] <= times[i] + Pace.AHEAD) ahead[count] = times[i + count++];
            ticks[i] = pace.next(ahead, count);
        }
        return ticks;
    }

    private static void evenly(int[] ticks) {
        for (int i = 1; i < ticks.length; i++) assertEquals(ticks[i - 1] + 1, ticks[i], "move " + i);
    }

    /** At 60 FPS a tick is up to a frame late, and here its time is close to where one tick of the replay ends. */
    @Test
    void movesThatAreALittleLateStayATickApart() {
        Random random = new Random(1);
        int[] times = new int[2000];
        for (int i = 0; i < times.length; i++) times[i] = 1040 + i * 50 + random.nextInt(17);
        int[] ticks = paced(times);
        evenly(ticks);
        assertEquals(times[1999] / 50.0, ticks[1999], 1.5);
    }

    /** After a slow frame the game does the ticks it missed all at once. */
    @Test
    void movesThatCameTogetherAreSpreadOut() {
        int[] times = new int[100];
        for (int i = 0; i < times.length; i++) times[i] = 1000 + (i > 40 && i < 47 ? 47 : i) * 50;
        int[] ticks = paced(times);
        evenly(ticks);
        assertEquals(times[99] / 50, ticks[99], 1);
    }

    /** Standing still writes nothing down, so the next move is only as far on as the clock says. */
    @Test
    void aPauseStaysAsLong() {
        int[] ticks = paced(1000, 1050, 1100, 9100, 9150, 9200);
        assertEquals(160, ticks[3] - ticks[2], 1);
        assertEquals(1, ticks[4] - ticks[3]);
        assertEquals(1, ticks[5] - ticks[4]);
    }

    /** The game's ticks and the clock never keep exactly the same pace. */
    @Test
    void aLongReplayStaysWithTheClock() {
        for (double tick : new double[]{49.96, 50.04}) {
            int[] times = new int[60_000];
            for (int i = 0; i < times.length; i++) times[i] = 1000 + (int) (i * tick);
            int[] ticks = paced(times);
            for (int i = 1; i < ticks.length; i++) assertEquals(times[i] / 50.0, ticks[i], 2, "move " + i);
        }
    }

    private static ByteBuf step(float yaw, float pitch) {
        return Unpooled.buffer().writeShort(1).writeDouble(1).writeDouble(2).writeDouble(3).writeFloat(yaw).writeFloat(pitch);
    }

    private ReplayFile turning(int count) throws IOException {
        Path path = folder.resolve("turning" + ReplayFile.EXTENSION);
        try (ReplayFile file = ReplayFile.create(path, new ReplayInfo())) {
            Records records = new Records(16);
            records.add(0, Packets.SELF, step(350, 0));
            for (int i = 1; i <= count; i++) records.add(50, Packets.SELF, step(350 + i * 6, i / 10f));
            file.add(records.bytes, records.length, 0, count * 50);
        }
        return ReplayFile.open(path);
    }

    /** Turning at a steady pace is just as steady between ticks, and past a full turn. */
    @Test
    void theViewTurnsSmoothly() throws IOException {
        try (ReplayFile file = turning(200)) {
            Steps steps = new Steps(file);
            List<Float> yaws = new ArrayList<>();
            for (int tick = 0; tick < 100; tick++) {
                steps.to(tick);
                steps.take(tick);
                if (tick < 5) continue;
                for (int part = 0; part < 10; part++) yaws.add(steps.look(tick, part / 10f).yaw());
            }
            for (int i = 1; i < yaws.size(); i++) assertEquals(0.6, yaws.get(i) - yaws.get(i - 1), 0.01, "frame " + i);
        }
    }

    @Test
    void goingBackGivesTheSame() throws IOException {
        try (ReplayFile file = turning(300)) {
            Steps steps = new Steps(file);
            Steps.Mark mark = null;
            List<byte[]> first = new ArrayList<>(), again = new ArrayList<>();
            List<Steps.Look> looks = new ArrayList<>(), looksAgain = new ArrayList<>();
            for (int tick = 0; tick < 400; tick++) {
                steps.to(tick);
                for (Steps.Step step : steps.take(tick)) if (tick > 50) first.add(step.body());
                if (tick > 50) looks.add(steps.look(tick, 0.3f));
                if (tick == 50) mark = steps.mark();
            }
            assertTrue(steps.take(1000).isEmpty());
            steps.back(mark);
            for (int tick = 51; tick < 400; tick++) {
                steps.to(tick);
                for (Steps.Step step : steps.take(tick)) again.add(step.body());
                looksAgain.add(steps.look(tick, 0.3f));
            }
            assertTrue(first.size() > 200);
            assertEquals(first.size(), again.size());
            for (int i = 0; i < first.size(); i++) assertArrayEquals(first.get(i), again.get(i));
            assertEquals(looks, looksAgain);
        }
    }

    /** A flick that stops must not swing past where it stopped. */
    @Test
    void theCurveNeverGoesPastItsEnds() {
        for (float at = 0; at <= 1; at += 0.05f) {
            assertEquals(90, Steps.curve(0, 90, 90, 90, at), 1e-3);
            float value = Steps.curve(0, 0, 90, 90, at);
            assertTrue(value >= 0 && value <= 90);
            assertEquals(10 + 10 * at, Steps.curve(0, 10, 20, 30, at), 1e-3);
        }
    }

    private ReplayFile written(Records records) throws IOException {
        Path path = folder.resolve("written" + ReplayFile.EXTENSION);
        try (ReplayFile file = ReplayFile.create(path, new ReplayInfo())) {
            file.add(records.bytes, records.length, 0, 10_000);
        }
        return ReplayFile.open(path);
    }

    /** What the mouse did between two ticks is seen as it was, not guessed. */
    @Test
    void theViewIsWhereEachFrameHadIt() throws IOException {
        Records records = new Records(16);
        Glance.Taker taker = new Glance.Taker();
        Random random = new Random(3);
        records.add(0, Packets.SELF, step(0, 0));
        float[][][] frames = new float[100][6][];
        for (int i = 0; i < 100; i++) {
            float yaw = 0, pitch = 0;
            for (int frame = 0; frame < 6; frame++) {
                float part = (frame * 40 + random.nextInt(40)) / 256f;
                yaw = 170 + random.nextFloat() * 20;
                pitch = random.nextFloat() * 60;
                taker.frame(part, yaw, pitch);
                frames[i][frame] = new float[]{part, yaw, pitch};
            }
            records.add(i == 0 ? 1000 : 50, Packets.GLANCE, taker.take(yaw, pitch, 0.1f, 0, i));
            records.add(0, Packets.SELF, step(yaw, pitch));
        }
        try (ReplayFile file = written(records)) {
            Steps steps = new Steps(file);
            int first = -1, seen = 0;
            for (int tick = 0; tick < 130; tick++) {
                steps.to(tick);
                for (Steps.Step step : steps.take(tick)) {
                    if (step.glance() == null) continue;
                    if (first < 0) first = tick;
                    int i = tick - first;
                    assertEquals(i, step.glance().walked());
                    // Frames that are almost one are only written once.
                    float before = -1;
                    for (float[] frame : frames[i]) {
                        if (frame[0] - before < 1 / 28f) continue;
                        before = frame[0];
                        Steps.Look look = steps.look(tick - 1, frame[0]);
                        assertEquals(frame[1], look.yaw(), 1e-3);
                        assertEquals(frame[2], look.pitch(), 1e-3);
                        seen++;
                    }
                }
            }
            assertTrue(seen > 500, seen + " frames");
        }
    }

    @Test
    void aMouseThatRestsTakesNoRoom() {
        Glance.Taker taker = new Glance.Taker();
        for (int frame = 0; frame < 20; frame++) taker.frame(frame / 20f, 30, 10);
        assertEquals(3 * Float.BYTES, taker.take(30, 10, 0, 0, 5).readableBytes() - 2 * 9, "the way there from nowhere");
        for (int frame = 0; frame < 20; frame++) taker.frame(frame / 20f, 30, 10);
        assertNull(taker.take(30, 10, 0, 0, 5));
        // It still says so if only the steps rock the view.
        for (int frame = 0; frame < 20; frame++) taker.frame(frame / 20f, 30, 10);
        assertEquals(0, Glance.read(taker.take(30, 10, 0.1f, 0, 6)).frames().length);
        // A flick there and back ends where it began, and was still one.
        taker.frame(0.2f, 30, 10);
        taker.frame(0.5f, 60, 10);
        taker.frame(0.8f, 30, 10);
        assertEquals(9, Glance.read(taker.take(30, 10, 0.1f, 0, 6)).frames().length);
    }

    /** A block they placed belongs to the tick they placed it in, whenever the disk or the network got its turn. */
    @Test
    void theirOwnGameKeepsToTheirTicks() throws IOException {
        Records records = new Records(16);
        records.add(0, Packets.SELF, step(0, 0));
        for (int i = 1; i <= 60; i++) {
            records.add(i == 1 ? 1000 : 45, Packets.OWN, Unpooled.buffer().writeByte(0x23).writeInt(i));
            records.add(3, 0x03, Unpooled.buffer().writeLong(i));
            records.add(2, Packets.SELF, step(i, 0));
        }
        try (ReplayFile file = written(records)) {
            Steps steps = new Steps(file);
            Steps.Mark mark = null;
            for (int round = 0; round < 2; round++) {
                int seen = 0;
                for (int tick = round == 0 ? 0 : 41; tick < 100; tick++) {
                    steps.to(tick);
                    for (Steps.Step step : steps.take(tick)) {
                        float yaw = Self.look(step.body())[0];
                        if (yaw == 0) continue;
                        assertEquals(1, step.own().size());
                        Steps.Own own = step.own().getFirst();
                        assertEquals(0x23, own.type());
                        assertEquals((int) yaw, Unpooled.wrappedBuffer(own.body()).getInt(0));
                        assertEquals(step.time() - 5, own.time());
                        seen++;
                    }
                    if (tick == 40 && round == 0) mark = steps.mark();
                }
                assertEquals(round == 0 ? 60 : 39, seen, 2);
                steps.back(mark);
            }
        }
    }

    /** Only what a player's game does by itself can come as that, and only numbers a camera can be at. */
    @Test
    void nonsenseIsLeftOut() throws IOException {
        Records records = new Records(16);
        records.add(0, Packets.SELF, step(0, 0));
        records.add(1000, Packets.OWN, Unpooled.buffer());
        for (int type : new int[]{0x02, 0x21, 0x26, 0x2B, 0x33, 0x40, 0xFF}) records.add(0, Packets.OWN, Unpooled.buffer().writeByte(type).writeLong(5));
        records.add(0, Packets.OWN, Unpooled.buffer().writeByte(0x25).writeInt(7));
        records.add(0, Packets.GLANCE, Unpooled.buffer().writeFloat(Float.NaN).writeFloat(0).writeFloat(0));
        records.add(5, Packets.SELF, step(10, 0));
        records.add(50, Packets.SELF, step(Float.NaN, 0));
        records.add(50, Packets.SELF, step(20, Float.POSITIVE_INFINITY));
        records.add(50, Packets.SELF, step(30, 0));
        try (ReplayFile file = written(records)) {
            Steps steps = new Steps(file);
            int own = 0;
            for (int tick = 0; tick < 60; tick++) {
                steps.to(tick);
                for (Steps.Step step : steps.take(tick)) {
                    own += step.own().size();
                    assertNull(step.glance());
                }
                Steps.Look look = steps.look(tick - 1, 0.5f);
                assertTrue(look == null || Float.isFinite(look.yaw()) && Float.isFinite(look.pitch()));
            }
            assertEquals(1, own);
        }
    }
}
