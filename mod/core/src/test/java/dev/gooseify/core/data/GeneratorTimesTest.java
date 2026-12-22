package dev.gooseify.core.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.gooseify.core.parse.Generators.Scheduled;
import dev.gooseify.core.util.Store;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GeneratorTimesTest {
    @TempDir
    Path folder;

    private GeneratorTimes times() { return new GeneratorTimes(new Store(folder), Runnable::run); }

    private static int left(GeneratorTimes times, boolean diamond, int teams, int at) { return times.next(diamond, teams, at).seconds(); }

    @Test
    void knowsTheTimetableFromTheStart() {
        var times = times();
        assertEquals(new Scheduled(30, 30, false), times.next(true, 8, 0));
        assertEquals(1, left(times, true, 8, 29));
        assertEquals(30, left(times, true, 8, 30));
        assertEquals(29, left(times, true, 8, 31));
        assertEquals(65, left(times, false, 8, 0));
        assertEquals(55, left(times, false, 4, 0));
        assertEquals(Scheduled.UNKNOWN, times.next(true, 8, -1));
        // Tier II at 6:00, when one spawns too.
        assertEquals(new Scheduled(22, 23, false), times.next(true, 8, 361));
        // The one on its way when tier III comes still spawns when it would have, at 18:16.
        assertEquals(16, left(times, true, 8, 1080));
        assertEquals(12, left(times, true, 8, 1096));
    }

    @Test
    void aGeneratorCorrectsItForLaterGames() {
        times().saw(false, 8, 100, 20, 0); // one at 2:00, where the timetable says 2:10
        var later = times();
        assertEquals(new Scheduled(20, 65, true), later.next(false, 8, 100));
        assertEquals(60, left(later, false, 8, 125));
        assertEquals(55, left(later, false, 4, 0));
        // What follows goes on from there: 11:45 is the last of tier I, and the next one was already on its way.
        assertEquals(new Scheduled(50, 50, false), later.next(false, 8, 720));
    }

    @Test
    void wholeSecondsDoNotMoveIt() {
        var times = times();
        times.saw(true, 8, 100, 15, 0);
        times.saw(true, 8, 100, 16, 500);
        times.saw(true, 8, 101, 13, 1000);
        assertEquals(15, left(times, true, 8, 100));
        times.saw(true, 8, 102, 10, 1500);
        assertEquals(12, left(times, true, 8, 100));
    }

    @Test
    void measuresTheTimeBetweenSpawns() {
        var times = times();
        times.saw(true, 8, 383, 1, 0);
        times.saw(true, 8, 384, 24, 500);
        assertEquals(23, times.next(true, 8, 385).every()); // once could be lag
        times.saw(true, 8, 407, 1, 23_500);
        times.saw(true, 8, 408, 24, 24_000);
        assertEquals(new Scheduled(24, 24, true), times.next(true, 8, 408));
        assertEquals(24, times().next(true, 8, 408).every());
        // Out of sight for a while: the jump says nothing.
        times.saw(false, 8, 100, 1, 50_000);
        times.saw(false, 8, 130, 40, 80_000);
        times.saw(false, 8, 170, 1, 120_000);
        times.saw(false, 8, 200, 40, 150_000);
        assertEquals(65, times.next(false, 8, 201).every());
    }

    @Test
    void ignoresWhatSaysNothing() throws Exception {
        var times = times();
        times.saw(true, 8, 359, 20, 0); // tiers are changing
        times.saw(true, 8, -1, 20, 0);
        times.saw(true, 8, 100, 500, 0);
        assertFalse(times.next(true, 8, 100).seen() || times.next(true, 8, 400).seen());
        Files.writeString(folder.resolve("generators.json"), "{\"diamond 1, 8 teams\": 5, \"emerald 1, 8 teams\": {\"every\": 9000, \"at\": 3}, \"diamond 2, 8 teams\": {\"at\": 390}}");
        assertFalse(times().next(false, 8, 100).seen());
        assertEquals(30, times().next(true, 8, 100).every());
        assertTrue(times().next(true, 8, 400).seen());
    }
}
