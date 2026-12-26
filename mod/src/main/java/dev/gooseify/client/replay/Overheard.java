package dev.gooseify.client.replay;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.apps.AppSounds;
import dev.gooseify.client.ui.Notices;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Records what the player's other apps play into the replay that's being recorded, each by itself. Only if they asked
 * for it, and only while there is one. It all happens on threads of its own.
 */
public final class Overheard {
    /** The player's own voice, among the ids of apps. None of them can have a colon. */
    static final String MICROPHONE = ":microphone";
    /** In seconds: how often it looks for apps that began to play, how long it goes on between two games, and when it tries again with one that can't be recorded. */
    private static final int LOOK = 1, LINGER = 20, AGAIN = 60;
    /** How often in a row this computer may refuse it all before it isn't asked again. */
    private static final int TRIES = 5;
    private static final int LONGEST_NAME = 40;

    /** Instead of this computer's own, for the test harness. */
    public static Supplier<AppSounds> source;

    /** What the player wants. */
    record Wanted(boolean apps, boolean microphone, String typed, List<String> without) {
        static Wanted of(boolean apps, boolean microphone, String typed) {
            List<String> without = new ArrayList<>();
            for (String each : typed.toLowerCase(Locale.ROOT).split(",")) {
                // As the task manager calls them.
                String name = each.strip().replaceAll("\\.exe$", "");
                if (!name.isEmpty()) without.add(name);
            }
            return new Wanted(apps, microphone, typed, without);
        }

        boolean has(String id, String name) {
            if (id.equals(MICROPHONE)) return microphone;
            String known = name.toLowerCase(Locale.ROOT);
            return apps && without.stream().noneMatch(each -> known.contains(each) || id.equals(each));
        }
    }

    private static final Overheard NOW = new Overheard();

    /** One app, or the microphone, that's being heard. */
    private static final class Heard implements AppSounds.Listener {
        final String id, name;
        AppSounds.Capture capture;
        private Recording into;
        private Tape tape;
        private boolean closed;

        Heard(String id, String name) {
            this.id = id;
            this.name = name.length() > LONGEST_NAME ? name.substring(0, LONGEST_NAME) : name;
        }

        @Override
        public synchronized void heard(long nanos, short[] samples, int frames) {
            // It's on its way for a moment, and nobody wants it any more.
            if (closed || !NOW.wanted.has(id, name)) return;
            Recording recording = Recorder.current();
            if (recording != into) begin(recording);
            if (tape != null) tape.heard(recording.sample(nanos), samples, frames);
        }

        private void begin(Recording recording) {
            into = recording;
            int number = recording == null ? -1 : recording.app(id, name);
            tape = number < 0 ? null : new Tape(id.equals(MICROPHONE) ? Tape.VOICE : Tape.MUSIC, (at, sound) -> {
                var body = Packets.buffer();
                body.writeByte(number).writeInt(at).writeBytes(sound);
                recording.add(Packets.APP, body);
            });
        }

        void close() {
            try {
                // Not while holding what heard() needs: the last of it still comes.
                capture.close();
            } catch (RuntimeException e) {
                Gooseify.LOG.warn("Can't stop recording {}", name, e);
            }
            synchronized (this) {
                closed = true;
                if (tape != null) tape.end();
            }
        }
    }

    private volatile Wanted wanted = Wanted.of(false, false, "");
    private ScheduledExecutorService work;

    // --- On its own thread ---
    private AppSounds sounds;
    /** In a row, and when to try again. */
    private int failures;
    private long again;
    private final Map<String, Heard> heard = new HashMap<>();
    /** When to try again with one of them. */
    private final Map<String, Long> refused = new HashMap<>();
    private long needed;

    private Overheard() {
    }

    /** Whether this computer's kind can do it at all. */
    static boolean isPossible() {
        return source != null || System.getProperty("os.name").startsWith("Windows");
    }

    /** Every tick, from the game's thread. */
    static void want(boolean apps, boolean microphone, String without) {
        if (!isPossible()) return;
        Wanted was = NOW.wanted;
        if (apps == was.apps && microphone == was.microphone && without.equals(was.typed)) return;
        NOW.wanted = Wanted.of(apps, microphone, without);
        if ((apps || microphone) && NOW.work == null) NOW.start();
    }

    private void start() {
        work = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "Gooseify app sound");
            thread.setDaemon(true);
            return thread;
        });
        work.scheduleWithFixedDelay(() -> {
            try {
                look();
            } catch (Throwable e) {
                Gooseify.LOG.warn("Recording the sound of other apps went wrong", e);
                closeAll();
                failed();
            }
        }, 0, LOOK, TimeUnit.SECONDS);
    }

    private void look() {
        Wanted wanted = this.wanted;
        long now = System.nanoTime();
        if (failures >= TRIES || failures > 0 && now - again < 0) return;
        boolean any = (wanted.apps || wanted.microphone) && Recorder.running();
        if (any) needed = now;
        else if (sounds == null) return;
        else if (!wanted.apps && !wanted.microphone || now - needed > TimeUnit.SECONDS.toNanos(LINGER)) {
            closeAll();
            return;
        }
        if (sounds == null) {
            sounds = source != null ? source.get() : AppSounds.open();
            if (sounds == null) {
                failed();
                return;
            }
        }
        List<AppSounds.App> playing = wanted.apps ? sounds.playing() : List.of();
        for (Iterator<Heard> each = heard.values().iterator(); each.hasNext(); ) {
            Heard one = each.next();
            if (wanted.has(one.id, one.name) && !one.capture.gone()) continue;
            each.remove();
            one.close();
        }
        failures = 0;
        if (!any) return;
        if (wanted.microphone) hear(MICROPHONE, "Microphone", now, sounds::microphone);
        for (AppSounds.App app : playing) if (wanted.has(app.id(), app.name())) hear(app.id(), app.name(), now, listener -> sounds.capture(app, listener));
    }

    /** Windows' sound may just be starting again, so that's not the end of it. */
    private void failed() {
        if (failures++ == 0) Notices.show(Notices.Kind.BAD, "Your computer's sound isn't recorded", "Windows can't do it right now. Your replays go on without it");
        again = System.nanoTime() + TimeUnit.SECONDS.toNanos(AGAIN);
    }

    private interface Opening {
        AppSounds.Capture open(AppSounds.Listener listener) throws IOException;
    }

    private void hear(String id, String name, long now, Opening opening) {
        if (heard.containsKey(id) || refused.containsKey(id) && now - refused.get(id) < 0) return;
        Heard one = new Heard(id, name);
        try {
            one.capture = opening.open(one);
            heard.put(id, one);
        } catch (IOException e) {
            if (refused.put(id, now + TimeUnit.SECONDS.toNanos(AGAIN)) != null) return;
            Gooseify.LOG.warn("Can't record the sound of {}: {}", name, e.getMessage());
            if (id.equals(MICROPHONE)) Notices.show(Notices.Kind.CAUTION, "Your microphone isn't recorded", e.getMessage());
        }
    }

    private void closeAll() {
        heard.values().forEach(Heard::close);
        heard.clear();
        AppSounds old = sounds;
        sounds = null;
        if (old != null) old.close();
    }
}
