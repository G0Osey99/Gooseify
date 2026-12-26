package dev.gooseify.dev;

import dev.gooseify.client.apps.AppSounds;
import dev.gooseify.client.replay.Overheard;
import dev.gooseify.client.replay.Playback;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** Other apps that play something, for a computer where nothing else can be heard. Each has a tone of its own, on for half of every second. */
final class FakeApps implements AppSounds {
    private static final int RATE = 48_000, PIECE = 4800;
    private static volatile List<App> playing = List.of();
    private static PrintWriter log;

    private record Tone(FakeApps from, double pitch, Listener listener, App app) implements Capture {
        @Override
        public boolean gone() {
            return app != null && !playing.contains(app);
        }

        @Override
        public void close() {
            synchronized (from) {
                from.tones.remove(this);
            }
        }
    }

    private final List<Tone> tones = new CopyOnWriteArrayList<>();
    private final Thread thread = new Thread(this::run, "Made-up apps");
    private volatile boolean closed;

    private FakeApps() {
        thread.setDaemon(true);
        thread.start();
    }

    static void play(String... names) {
        Overheard.source = FakeApps::new;
        List<App> apps = new ArrayList<>();
        for (String name : names) apps.add(new App(name.toLowerCase(Locale.ROOT), name, 0));
        playing = apps;
        Harness.say("APPS " + apps);
    }

    /** The tone is on in the first half of each second of the computer's own clock, so its place in a replay says when it was heard. */
    private void run() {
        long next = System.nanoTime();
        short[] samples = new short[PIECE * 2];
        while (!closed) {
            // As late as the real ones.
            long wait = next + 250_000_000L - System.nanoTime();
            if (wait > 0) {
                try {
                    Thread.sleep(wait / 1_000_000 + 1);
                } catch (InterruptedException e) {
                    return;
                }
            }
            synchronized (this) {
                for (Tone tone : tones) {
                    for (int i = 0; i < PIECE; i++) {
                        double seconds = Math.floorMod(next, 3_600_000_000_000L) / 1e9 + i / (double) RATE;
                        double sound = tone.gone() || seconds % 1 >= 0.5 ? 0 : 0.2 * Math.sin(2 * Math.PI * tone.pitch * seconds);
                        samples[i * 2] = samples[i * 2 + 1] = (short) (sound * 32767);
                    }
                    tone.listener.heard(next, samples, PIECE);
                }
            }
            next += PIECE * 1_000_000_000L / RATE;
        }
    }

    @Override
    public List<App> playing() {
        return playing;
    }

    /** 500 Hz for the first, 1000 for the next, and so on. */
    @Override
    public Capture capture(App app, Listener listener) throws IOException {
        if (!playing.contains(app)) throw new IOException(app + " is gone");
        return add(new Tone(this, 500 * (playing.indexOf(app) + 1), listener, app));
    }

    @Override
    public Capture microphone(Listener listener) {
        return add(new Tone(this, 250, listener, null));
    }

    private Tone add(Tone tone) {
        tones.add(tone);
        Harness.say("APPS capture " + tone.pitch + " Hz, " + tone.app);
        return tone;
    }

    @Override
    public void close() {
        closed = true;
        Harness.say("APPS closed with " + tones.size() + " left");
    }

    static void clock() {
        try {
            var time = Class.forName("dev.gooseify.client.replay.Recorder").getDeclaredMethod("time");
            time.setAccessible(true);
            Harness.say("APPS at " + time.invoke(null) + " ms in the recording it's " + System.nanoTime() / 1_000_000 % 1000 + " ms into a second");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Whether this computer's own sound is being listened to for a replay, which only Windows can do. */
    static void real() {
        if (!System.getProperty("os.name").startsWith("Windows")) return;
        try {
            Object now = field(null, Overheard.class, "NOW"), sounds = field(now, "sounds");
            Harness.say(sounds == null ? "CHECK FAILED: this computer's sound isn't listened to" : "APPS real, with " + ((Map<?, ?>) field(now, "heard")).keySet());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // --- What the viewer plays of it ---

    static void watch(String file, Path folder) {
        if (log != null) log.close();
        log = null;
        if (file.equals("end")) return;
        try {
            log = new PrintWriter(Files.newBufferedWriter(folder.resolve(file)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void frame() {
        Playback replay = Playback.now();
        if (log == null || replay == null) return;
        try {
            Object speaker = field(replay, "speaker");
            int source = (int) field(speaker, "source"), waiting = (int) field(speaker, "waiting");
            double next = (double) field(speaker, "next"), speed = (double) field(speaker, "speed");
            boolean on = source != 0 && AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) == AL10.AL_PLAYING;
            double at = source == 0 ? 0 : next - (waiting * 1024 - AL10.alGetSourcei(source, AL11.AL_SAMPLE_OFFSET)) * speed;
            log.printf("%d,%.2f,%b,%d,%.2f,%.2f%n", System.nanoTime() / 1000, (double) field(replay, "time"), on, waiting, at / 48, replay.speed);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object field(Object of, String name) throws ReflectiveOperationException {
        return field(of, of.getClass(), name);
    }

    private static Object field(Object of, Class<?> in, String name) throws ReflectiveOperationException {
        Field field = in.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(of);
    }
}
