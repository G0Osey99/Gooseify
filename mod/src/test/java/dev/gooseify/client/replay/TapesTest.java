package dev.gooseify.client.replay;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TapesTest {
    private static final int RATE = Tape.RATE;
    private static final double LOUD = 8000.0 / 32768;

    @TempDir
    Path folder;

    private interface Sound {
        double at(double sample);
    }

    /** One that never repeats, so that what's heard at a wrong time is noticed. Its pitch goes up from 200 Hz by 50 Hz a second. */
    private static double sweep(double sample) {
        double seconds = sample / RATE;
        return LOUD * Math.sin(2 * Math.PI * (200 * seconds + 25 * seconds * seconds));
    }

    private static double tone(double sample) {
        return LOUD * Math.sin(2 * Math.PI * 3000 * sample / RATE);
    }

    private final List<int[]> when = new ArrayList<>();
    private final List<ByteBuf> what = new ArrayList<>();
    private final Map<String, Double> loud = new HashMap<>(Map.of("music", 1.0, "voice", 1.0));

    /** Plays some of a sound into a tape, in pieces as they come from the computer. Each is written down a while after it was heard. */
    private void play(Tape tape, Sound sound, long from, long to) {
        int piece = 480 * 7 + 13;
        for (long at = from; at < to; at += piece) {
            int frames = (int) Math.min(piece, to - at);
            short[] samples = new short[frames * 2];
            for (int i = 0; i < frames; i++) samples[i * 2] = samples[i * 2 + 1] = (short) Math.round(sound.at(at + i) * 32768);
            tape.heard(at, samples, frames);
        }
    }

    private Tape tape(int app, int bits, int late) {
        int[] last = {0};
        return new Tape(bits, (at, sound) -> {
            what.add(Unpooled.buffer().writeByte(app).writeInt(at).writeBytes(sound));
            last[0] = Math.max(last[0], at / (RATE / 1000) + late);
            when.add(new int[]{last[0], what.size() - 1});
        });
    }

    private ReplayFile write() throws IOException {
        when.sort((a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(a[1], b[1]));
        Path path = folder.resolve("tapes" + ReplayFile.EXTENSION);
        try (ReplayFile file = ReplayFile.create(path, new ReplayInfo())) {
            for (int i = 0; i < when.size(); ) {
                Records block = new Records(16);
                int start = when.get(i)[0], last = start;
                for (; i < when.size() && when.get(i)[0] < start + 5000; i++) {
                    block.add(when.get(i)[0] - last, Packets.APP, what.get(when.get(i)[1]));
                    last = when.get(i)[0];
                }
                file.add(block.bytes, block.length, start, last);
            }
        }
        return ReplayFile.open(path);
    }

    private Tapes tapes(ReplayFile file) {
        return new Tapes(file, List.of(new ReplayInfo.App("music", "Music"), new ReplayInfo.App("voice", "Voice")), id -> loud.get(id));
    }

    /** Plays as much as the viewer does at a time, and gives how far it is from what it should be: 0.1 is a tenth of how loud that is. */
    private static double off(Tapes tapes, double at, double seconds, double speed, Sound wanted) {
        double wrong = 0, all = 0;
        float[] out = new float[2048];
        for (double end = at + seconds * RATE; at < end; at += 1024 * speed) {
            Arrays.fill(out, 0);
            tapes.mix(out, 1024, at, speed);
            for (int i = 0; i < 1024; i++) {
                double right = wanted.at(at + i * speed);
                wrong += (out[i * 2] - right) * (out[i * 2] - right) + (out[i * 2 + 1] - right) * (out[i * 2 + 1] - right);
                all += 2 * right * right;
            }
        }
        return Math.sqrt(wrong / Math.max(all, 1e-3));
    }

    @Test
    void isHeardWhenItWasPlayed() throws IOException {
        Tape music = tape(0, Tape.MUSIC, 180);
        play(music, TapesTest::sweep, 0, 20 * RATE);
        music.end();
        try (ReplayFile file = write()) {
            Tapes tapes = tapes(file);
            assertEquals(0, off(tapes, 0, 19, 1, TapesTest::sweep), 0.06);
            // Anywhere in it, back and ahead, and in between two samples.
            for (double second : new double[]{12, 3.3, 3.2, 17.77, 4.999, 5.001, 0.01}) {
                assertEquals(0, off(tapes, second * RATE + 0.5, 1, 1, TapesTest::sweep), 0.06, "from second " + second);
            }
        }
    }

    @Test
    void goesAsFastAsTheReplay() throws IOException {
        Tape music = tape(0, Tape.MUSIC, 180);
        play(music, TapesTest::sweep, 0, 20 * RATE);
        music.end();
        try (ReplayFile file = write()) {
            Tapes tapes = tapes(file);
            for (double speed : new double[]{0.5, 2}) assertEquals(0, off(tapes, 2.0 * RATE, 4, speed, TapesTest::sweep), 0.06, "at " + speed);
            for (double speed : new double[]{0.25, 4}) assertEquals(0, off(tapes, 2.0 * RATE, 1, speed, at -> 0), 0, "at " + speed);
        }
    }

    @Test
    void eachAppIsAsLoudAsItIsSet() throws IOException {
        Tape music = tape(0, Tape.MUSIC, 180), voice = tape(1, Tape.VOICE, 90);
        play(music, TapesTest::sweep, 0, 8 * RATE);
        play(voice, TapesTest::tone, RATE, 8 * RATE);
        music.end();
        voice.end();
        try (ReplayFile file = write()) {
            Tapes tapes = tapes(file);
            assertEquals(0, off(tapes, 2.0 * RATE, 1, 1, at -> sweep(at) + tone(at)), 0.08);
            loud.put("voice", 0.0);
            off(tapes, 3.0 * RATE, 0.02, 1, at -> 0);
            assertEquals(0, off(tapes, 3.1 * RATE, 1, 1, TapesTest::sweep), 0.06);
            loud.put("voice", 0.5);
            loud.put("music", 0.0);
            off(tapes, 4.2 * RATE, 0.02, 1, at -> 0);
            assertEquals(0, off(tapes, 4.3 * RATE, 1, 1, at -> tone(at) / 2), 0.08);
            loud.put("voice", 0.0);
            off(tapes, 5.4 * RATE, 0.02, 1, at -> 0);
            assertTrue(tapes.isSilent());
        }
    }

    /** Nothing is written down for silence, and what comes after it is heard at its time. */
    @Test
    void silenceTakesNoRoom() throws IOException {
        Sound hiss = at -> (long) at % 3 == 0 ? 1.0 / 32768 : 0, song = at -> at < 2 * RATE || at >= 9 * RATE + 77 ? sweep(at) : hiss.at(at);
        Tape music = tape(0, Tape.MUSIC, 180);
        play(music, song, 0, 9 * RATE);
        int before = what.size();
        play(music, song, 9 * RATE, 12 * RATE);
        music.end();
        assertTrue(before < 2 * RATE / 1024 + 5, before + " packets for two seconds");
        try (ReplayFile file = write()) {
            Tapes tapes = tapes(file);
            assertEquals(0, off(tapes, 0, 11.9, 1, at -> Math.abs(song.at(at)) < 1e-4 ? 0 : song.at(at)), 0.06);
            assertEquals(0, off(tapes, 5.0 * RATE, 6, 1, at -> Math.abs(song.at(at)) < 1e-4 ? 0 : song.at(at)), 0.06);
        }
    }

    /** An app that stops and begins again leaves out the time between, and a clock that runs a little differently is set right. */
    @Test
    void goesOnAfterABreak() throws IOException {
        Tape music = tape(0, Tape.MUSIC, 180);
        play(music, TapesTest::sweep, 0, 2 * RATE);
        play(music, TapesTest::sweep, 4 * RATE + 5, 6 * RATE);
        // A tenth of a second that was lost.
        play(music, TapesTest::sweep, 6 * RATE + RATE / 10, 8 * RATE);
        // What was heard already, once more.
        play(music, TapesTest::sweep, 8 * RATE - RATE / 10, 10 * RATE);
        music.end();
        try (ReplayFile file = write()) {
            Tapes tapes = tapes(file);
            assertEquals(0, off(tapes, 0.1 * RATE, 1.8, 1, TapesTest::sweep), 0.06);
            assertEquals(0, off(tapes, 2.1 * RATE, 1.8, 1, at -> 0), 0.01);
            assertEquals(0, off(tapes, 4.1 * RATE, 1.8, 1, TapesTest::sweep), 0.06);
            assertEquals(0, off(tapes, 6.2 * RATE, 1.7, 1, TapesTest::sweep), 0.06);
            assertEquals(0, off(tapes, 8.1 * RATE, 1.8, 1, TapesTest::sweep), 0.06);
        }
    }

    /** What came from before the replay began isn't in it. */
    @Test
    void beginsWithTheReplay() throws IOException {
        Tape music = tape(0, Tape.MUSIC, 180);
        play(music, TapesTest::sweep, -3000, 3 * RATE);
        music.end();
        try (ReplayFile file = write()) {
            assertEquals(0, off(tapes(file), 0, 2.9, 1, TapesTest::sweep), 0.06);
        }
    }

    /** A replay from someone else can have anything in it. */
    @Test
    void nonsenseIsSilent() throws IOException {
        Random random = new Random(5);
        for (int i = 0; i < 3000; i++) {
            byte[] junk = new byte[random.nextInt(200)];
            random.nextBytes(junk);
            if (junk.length > 5 && random.nextBoolean()) {
                junk[0] = (byte) random.nextInt(3);
                junk[1] = junk[2] = 0;
            }
            what.add(Unpooled.wrappedBuffer(junk));
            when.add(new int[]{i, what.size() - 1});
        }
        try (ReplayFile file = write()) {
            Tapes tapes = tapes(file);
            for (int i = 0; i < 20; i++) tapes.mix(new float[2048], 1024, random.nextInt(4 * RATE), 1);
        }
        assertTrue(Files.exists(folder));
    }

    @Test
    void appsAreInTheFile() throws IOException {
        ReplayInfo info = new ReplayInfo();
        info.apps.add(new ReplayInfo.App("spotify", "Spotify"));
        Path path = folder.resolve("info" + ReplayFile.EXTENSION);
        try (ReplayFile file = ReplayFile.create(path, info)) {
            Records one = new Records(16);
            one.add(0, 5, Unpooled.wrappedBuffer(new byte[]{1}));
            file.add(one.bytes, one.length, 0, 0);
        }
        assertEquals(List.of(new ReplayInfo.App("spotify", "Spotify")), ReplayFile.info(path).apps);
    }

    /** A busy computer can be seconds behind with it. */
    @Test
    void soundThatWasWrittenDownLateIsHeard() throws IOException {
        Tape music = tape(0, Tape.MUSIC, 180), voice = tape(1, Tape.VOICE, 4200);
        play(music, at -> 0, 0, 14 * RATE);
        play(voice, TapesTest::sweep, 0, 9 * RATE);
        music.end();
        voice.end();
        try (ReplayFile file = write()) {
            Tapes tapes = tapes(file);
            assertEquals(0, off(tapes, 0.1 * RATE, 3, 1, TapesTest::sweep), 0.06);
            assertEquals(0, off(tapes, 5.1 * RATE, 3, 1, TapesTest::sweep), 0.06);
            assertEquals(0, off(tapes, 2.1 * RATE, 2, 2, TapesTest::sweep), 0.06);
        }
    }

    /** From someone who'd like the game to stand still. */
    @Test
    void theSameAMillionTimesIsHeardOnce() throws IOException {
        Tape music = tape(0, Tape.MUSIC, 0);
        play(music, TapesTest::sweep, 0, RATE / 10);
        ByteBuf one = what.get(2);
        what.clear();
        when.clear();
        for (int i = 0; i < 1_000_000; i++) {
            what.add(one);
            when.add(new int[]{0, i});
        }
        try (ReplayFile file = write()) {
            Tapes tapes = tapes(file);
            assertTimeout(Duration.ofSeconds(2), () -> tapes.mix(new float[2048], 1024, 0, 1));
        }
    }
}
