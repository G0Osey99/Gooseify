package dev.gooseify.client.apps;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Collectors;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The real thing: other programs play tones, and each has to be heard by itself. Skipped where there's nothing to play on, as on GitHub's machines. */
@EnabledOnOs(OS.WINDOWS)
@Timeout(120)
class WindowsSoundsTest {
    private static final int LOW = 440, HIGH = 1000;
    private static final long SECOND = 1_000_000_000, MS = 1_000_000;

    private static final AppSounds.Listener QUIETLY = (nanos, samples, frames) -> {
    };

    @TempDir
    static Path folder;
    private static Path lowExe, highExe, quietExe;
    private AppSounds sounds;
    private Clock clock;

    @BeforeAll
    static void makeApps() throws Exception {
        lowExe = Tone.make(folder, "gooselow", "Goose Low");
        highExe = Tone.make(folder, "goosehigh", "Goose High");
        quietExe = Tone.make(folder, "goosequiet", "Goose Quiet");
        try (Tone tone = new Tone(lowExe, LOW, 0)) {
            assumeTrue(tone.pid != 0, "There's no sound device");
        }
    }

    @BeforeEach
    void open() {
        clock = new Clock();
        sounds = AppSounds.open();
        assertNotNull(sounds);
    }

    @AfterEach
    void close() {
        if (sounds != null) sounds.close();
    }

    private static AppSounds.App app(Tone tone, String id) {
        return new AppSounds.App(id, id, tone.pid);
    }

    private static void await(BooleanSupplier what, double seconds) throws InterruptedException {
        long until = System.nanoTime() + (long) (seconds * SECOND);
        while (!what.getAsBoolean()) {
            assertTrue(System.nanoTime() < until, "Still not after " + seconds + " s");
            Thread.sleep(20);
        }
    }

    private static void print(String text, Object... values) {
        System.out.println("[sound] " + text.formatted(values));
    }

    @Test
    void hearsEachAppByItself() throws Exception {
        Heard low = new Heard(), high = new Heard();
        try (Tone lowTone = new Tone(lowExe, LOW, 25); Tone highTone = new Tone(highExe, HIGH, 50); Tone quietTone = new Tone(quietExe, 700, 50)) {
            assertEquals(List.of(), geese());
            try (var lowCapture = sounds.capture(app(lowTone, "gooselow"), low); var highCapture = sounds.capture(app(highTone, "goosehigh"), high)) {
                Thread.sleep(500);
                long lowAt = clock.at(lowTone.play()), highAt = clock.at(highTone.play());

                long asked = System.nanoTime();
                Map<String, AppSounds.App> playing = sounds.playing().stream().collect(Collectors.toMap(AppSounds.App::id, Function.identity()));
                print("listing took %.1f ms: %s", (System.nanoTime() - asked) / 1e6, playing.values());
                assertEquals("Goose Low", playing.get("gooselow").name());
                assertEquals("Goose High", playing.get("goosehigh").name());
                assertEquals(lowTone.pid, playing.get("gooselow").pid());
                assertFalse(playing.containsKey("goosequiet"));

                Thread.sleep(2500);
                double lowLevel = low.level(LOW, highAt + SECOND / 2, 2), highInLow = low.level(HIGH, highAt + SECOND / 2, 2);
                double highLevel = high.level(HIGH, highAt + SECOND / 2, 2), lowInHigh = high.level(LOW, highAt + SECOND / 2, 2);
                print("low app: %d Hz at %.5f, %d Hz at %.7f; high app: %d Hz at %.5f, %d Hz at %.7f", LOW, lowLevel, HIGH, highInLow, HIGH, highLevel, LOW, lowInHigh);
                assertEquals(0.25, lowLevel, 0.01);
                assertEquals(0.5, highLevel, 0.02);
                assertEquals(0, highInLow, 0.0002);
                assertEquals(0, lowInHigh, 0.0002);

                double lowOff = (low.begins(lowAt - SECOND / 2, 0.005) - lowAt) / 1e6, highOff = (high.begins(highAt - SECOND / 2, 0.005) - highAt) / 1e6;
                print("first heard %.2f ms and %.2f ms after it came out of the speakers", lowOff, highOff);
                assertEquals(0, lowOff, 60);
                assertEquals(0, highOff, 60);

                // A pause must not shift what follows.
                lowTone.stop();
                Thread.sleep(3000);
                lowAt = clock.at(lowTone.play());
                Thread.sleep(500);
                double again = (low.begins(lowAt - SECOND / 2, 0.005) - lowAt) / 1e6;
                print("after a pause %.2f ms; pauses in what was heard: %d and %d", again, low.pauses, high.pauses);
                assertEquals(lowOff, again, 25);

                assertFalse(lowCapture.gone());
                lowTone.close();
                long closed = System.nanoTime();
                await(lowCapture::gone, 5);
                print("gone %.0f ms after the app closed", (System.nanoTime() - closed) / 1e6);
                assertFalse(highCapture.gone());
            }
            double before = high.seconds();
            Thread.sleep(200);
            assertEquals(before, high.seconds());
        }
    }

    /** The phase of a tone tells far better than its beginning whether times stay right. */
    @Test
    void timesStayRight() throws Exception {
        Heard heard = new Heard();
        boolean[] busy = {false};
        AppSounds.Listener slow = (nanos, samples, frames) -> {
            heard.heard(nanos, samples, frames);
            if (!busy[0]) return;
            busy[0] = false;
            try {
                Thread.sleep(1500);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        };
        try (Tone tone = new Tone(lowExe, LOW, 25); var ignored = sounds.capture(app(tone, "gooselow"), slow)) {
            Thread.sleep(300);
            long at = clock.at(tone.play()) + SECOND / 5;
            Thread.sleep(5000);
            busy[0] = true;
            Thread.sleep(6000);
            double first = heard.phase(LOW, at, 0.1), worst = 0, quietest = 1;
            for (long t = at; t < at + 10 * SECOND; t += SECOND / 10) {
                double off = heard.phase(LOW, t, 0.1) - first - (t - at) * 1e-9 * LOW;
                off -= Math.rint(off);
                worst = Math.max(worst, Math.abs(off) / LOW * 1000);
                quietest = Math.min(quietest, heard.level(LOW, t, 0.1));
            }
            print("over 10 s, with this side asleep for 1.5 s of them, times are off by %.3f ms at most; quietest %.4f of 0.25; pauses: %d", worst, quietest, heard.pauses);
            assertEquals(0.25, quietest, 0.01);
            assertEquals(0, heard.pauses);
            assertTrue(worst < 1.1, worst + " ms");
        }
    }

    @Test
    void hearsAllOfAnApp() throws Exception {
        Heard heard = new Heard();
        try (Tone app = new Tone(lowExe, 300, 10); var ignored = sounds.capture(app(app, "gooselow"), heard)) {
            // As Discord and browsers do: another process of the same app plays.
            app.start(lowExe, LOW, 20);
            Thread.sleep(1500);
            long own = System.nanoTime() - SECOND;
            print("a process it started: %d Hz at %.4f", LOW, heard.level(LOW, own, 0.8));
            assertEquals(0.2, heard.level(LOW, own, 0.8), 0.01);
            app.play();
            Thread.sleep(1500);
            long both = System.nanoTime() - SECOND;
            print("both of its processes: %.4f and %.4f", heard.level(300, both, 0.8), heard.level(LOW, both, 0.8));
            assertEquals(0.1, heard.level(300, both, 0.8), 0.01);
            assertEquals(0.2, heard.level(LOW, both, 0.8), 0.01);
        }
    }

    /** Windows gives no process's sound without that of those it started. So an app that plays itself can't be recorded while another one is inside. */
    @Test
    void doesNotRecordAnAppWithAnotherOneInside() throws Exception {
        Heard heard = new Heard();
        try (Tone app = new Tone(lowExe, LOW, 20)) {
            app.play();
            var capture = sounds.capture(app(app, "gooselow"), heard);
            Thread.sleep(1000);
            // As when a link starts the browser.
            long at = clock.at(app.start(highExe, HIGH, 20));
            await(capture::gone, 3);
            capture.close();
            double foreign = Math.max(0, (heard.ended() - at) / 1e6);
            print("after an app started another one, it was gone, with %.0f ms of the other one in it", foreign);
            assertTrue(foreign < 1500);
            assertEquals(List.of("goosehigh"), geese());
            assertEquals("gooselow can't be told apart from an app it started", assertThrows(IOException.class, () -> sounds.capture(app(app, "gooselow"), heard)).getMessage());
            // It's back once the other one has closed.
            ProcessHandle.of(app.pid).orElseThrow().children().forEach(ProcessHandle::destroy);
            await(() -> geese().equals(List.of("gooselow")), 5);
            sounds.capture(app(app, "gooselow"), QUIETLY).close();
        }
    }

    private List<String> geese() {
        return sounds.playing().stream().map(AppSounds.App::id).filter(id -> id.startsWith("goose")).toList();
    }

    /** Discord and browsers have a process just for sound, and that one starts nobody. */
    @Test
    void leavesOutOtherAppsThatItStarted() throws Exception {
        Heard heard = new Heard();
        try (Tone app = new Tone(lowExe, 0, 0)) {
            app.start(lowExe, LOW, 20);
            AppSounds.App found = sounds.playing().stream().filter(one -> one.id().equals("gooselow")).findFirst().orElseThrow();
            assertNotEquals(app.pid, found.pid());
            try (var ignored = sounds.capture(found, heard)) {
                Thread.sleep(1500);
                long at = clock.at(app.start(highExe, HIGH, 20));
                Thread.sleep(3000);
                int foreign = 0, holes = 0;
                for (long t = at - SECOND / 5; t < at + 3 * SECOND; t += SECOND / 50) {
                    if (heard.level(HIGH, t, 0.02) > 0.02) foreign++;
                    if (heard.level(LOW, t, 0.02) < 0.15) holes++;
                }
                double own = heard.level(LOW, at + 2 * SECOND, 1), other = heard.level(HIGH, at + 2 * SECOND, 1);
                print("an app it started was heard for %d ms, and its own sound was away for %d ms; after that %.4f and %.7f", foreign * 20, holes * 20, own, other);
                assertEquals(0.2, own, 0.01);
                assertEquals(0, other, 0.0002);
                assertTrue(foreign * 20 < 2000 && holes * 20 < 200);
            }
        }
    }

    @Test
    void microphone() throws Exception {
        Heard heard = new Heard();
        AppSounds.Capture capture;
        try {
            capture = sounds.microphone(heard);
        } catch (IOException e) {
            print("microphone: %s", e.getMessage());
            assumeTrue(false, e.getMessage());
            return;
        }
        try (capture; Tone tone = new Tone(lowExe, LOW, 25)) {
            Thread.sleep(500);
            assertFalse(capture.gone());
            long at = clock.at(tone.play());
            Thread.sleep(1500);
            // Only a virtual cable brings the speakers' sound to the microphone.
            double level = heard.level(LOW, System.nanoTime() - SECOND, 0.8);
            print("microphone: heard for %.2f s, %d Hz at %.4f, pauses: %d", heard.seconds(), LOW, level, heard.pauses);
            assertTrue(heard.seconds() > 1.5);
            if (level < 0.1) return;
            // Back to where it began, as the cable first lets out what it still had from the last time.
            long begin = at + SECOND / 2;
            while (heard.level(LOW, begin, 0.01) > level / 2) begin -= MS;
            double off = (begin - at) / 1e6 + 5;
            // How much of that is the cable's own delay can't be told.
            print("microphone: first heard some %.0f ms after it came out of the speakers", off);
            assertTrue(off > -20);
        }
    }

    @Test
    void goesByTheVolumeMixer() throws Exception {
        Heard heard = new Heard();
        try (Tone tone = new Tone(lowExe, LOW, 40); var ignored = sounds.capture(app(tone, "gooselow"), heard)) {
            tone.play();
            tone.volume(50);
            Thread.sleep(1500);
            double level = heard.level(LOW, System.nanoTime() - SECOND, 0.8);
            tone.volume(100);
            print("at half the volume, %.4f of 0.4 is heard", level);
            assertEquals(0.2, level, 0.01);
        }
    }

    @Test
    void saysWhatIsWrong() throws Exception {
        assertEquals("Spotify isn't running any more", assertThrows(IOException.class, () -> sounds.capture(new AppSounds.App("nosuchapp", "Spotify", 4), QUIETLY)).getMessage());
        try (Tone tone = new Tone(lowExe, LOW, 25)) {
            var broken = sounds.capture(app(tone, "gooselow"), (nanos, samples, frames) -> {
                throw new IllegalStateException("On purpose");
            });
            await(broken::gone, 3);
            broken.close();
            // One that closes itself, on Windows' side of the fence.
            AppSounds.Capture[] self = new AppSounds.Capture[1];
            int[] times = {0};
            self[0] = sounds.capture(app(tone, "gooselow"), (nanos, samples, frames) -> {
                times[0]++;
                if (self[0] != null) self[0].close();
            });
            await(self[0]::gone, 3);
        }
        sounds.close();
        assertEquals(List.of(), sounds.playing());
        assertThrows(IOException.class, () -> sounds.microphone(QUIETLY));
        sounds.close();
    }

    @Test
    void leavesNothingBehind() throws Exception {
        try (Tone low = new Tone(lowExe, LOW, 1); Tone high = new Tone(highExe, HIGH, 1)) {
            low.play();
            high.play();
            int[] handles = new int[5];
            for (int part = 0; part < handles.length; part++) {
                for (int i = 0; i < 50; i++) rounds(low, high);
                handles[part] = handles();
            }
            print("handles after 50, 100, 150, 200 and 250 rounds: %d, %d, %d, %d, %d", handles[0], handles[1], handles[2], handles[3], handles[4]);
            // Windows Server 2022 itself forgets one or two timers whenever it stops recording an app. Newer ones don't.
            int lost = Windows.build() == 20348 ? 200 * 4 : 0;
            assertTrue(handles[4] - handles[0] < lost + 40, "Handles grew");
        }
    }

    private void rounds(Tone low, Tone high) throws IOException {
        try (AppSounds one = AppSounds.open()) {
            assertNotNull(one);
            assertTrue(one.playing().size() >= 2);
            try (var a = one.capture(app(low, "gooselow"), QUIETLY); var b = one.capture(app(high, "goosehigh"), QUIETLY)) {
                assertFalse(a.gone() || b.gone());
            }
        }
    }

    private static int handles() {
        MethodHandle count = Windows.function("kernel32", "GetProcessHandleCount", JAVA_INT, ADDRESS, ADDRESS);
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            assertTrue((int) count.invokeExact(MemorySegment.ofAddress(-1), out) != 0);
            return out.get(JAVA_INT, 0);
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }
}
