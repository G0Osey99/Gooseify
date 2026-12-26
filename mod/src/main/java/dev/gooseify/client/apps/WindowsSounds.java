package dev.gooseify.client.apps;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;

/**
 * Windows' own recording of single apps. One thread, the worker, opens and closes everything and calls the listeners, and {@link Reader} is the other, which
 * only fetches.
 */
final class WindowsSounds implements AppSounds {
    private static final Logger LOG = LogManager.getLogger("Gooseify");
    /** Windows 10 2004. Microsoft only promises it from 20348 on, but it's there, and OBS uses it. */
    private static final int OLDEST_BUILD = 19041;
    /** In ms: how often sound is passed on, and how often it's checked which processes an app has. */
    private static final int PASS = 50, LOOK = 1000;
    private static final int PATIENCE = 2000;
    private static final int PLAYS = 0, RECORDS = 1, IN_USE = 1;
    /** What Windows calls the devices for calls, and those for everything else. */
    private static final int FOR_CALLS = 2, FOR_ALL = 0;
    private static final int ACTIVE = 1, EXPIRED = 2;
    private static final int LIST_DEVICES = 3, DEFAULT_DEVICE = 4, COUNT = 3, ITEM = 4, ACTIVATE = 3, LIST_SESSIONS = 5, STATE = 3, PROCESS = 14;
    private static final int ANY_PLACE = 23;
    private static final int DENIED = 0x80070005, NOT_FOUND = 0x80070490, TAKEN = 0x8889000A, NO_SPEAKERS = 0x88890010;

    /** All processes, those that could play sound, and those that do. */
    private record Look(Processes processes, Set<Integer> sounding, Set<Integer> playing) {
        Set<Integer> of(String id, Set<Integer> now) {
            return processes.of(id, now, sounding);
        }
    }

    /** An app or the microphone. Only {@link #gone} is for other threads. */
    private final class Source implements Capture {
        /** Null for the microphone. */
        final String id;
        final Mix mix;
        final List<Stream> streams = new ArrayList<>();
        volatile boolean gone;
        boolean closed;

        Source(String id, Listener listener) {
            this.id = id;
            mix = new Mix(listener);
        }

        void listen(int pid) throws IOException {
            boolean app = id != null;
            Stream stream = Stream.open(pid, app ? Activation.client(pid) : defaultMicrophone(), app ? Stream.LOOPBACK : Stream.CONVERT, reader.event(), mix.new Voice());
            streams.add(stream);
            reader.add(stream);
        }

        void drop(Stream stream) {
            streams.remove(stream);
            reader.remove(stream);
            stream.close();
        }

        void pass() {
            for (int i = streams.size() - 1; i >= 0; i--) if (streams.get(i).over()) drop(streams.get(i));
            if (streams.isEmpty() && id == null) end();
            else mix.sendUntil(System.nanoTime());
        }

        /** Listens to the processes the app has now. */
        void look(Look look) {
            Set<Integer> now = new HashSet<>();
            for (Stream stream : streams) now.add(stream.pid);
            Set<Integer> wanted = look.of(id, now);
            for (Stream stream : List.copyOf(streams)) if (!wanted.remove(stream.pid)) drop(stream);
            for (int pid : wanted) {
                try {
                    listen(pid);
                } catch (IOException e) {
                    // It may have ended just now. The next look will tell.
                    LOG.debug("Can't listen to a process of {}", id, e);
                }
            }
            if (streams.isEmpty()) end();
        }

        void end() {
            if (gone) return;
            List.copyOf(streams).forEach(this::drop);
            mix.sendAll();
            gone = true;
        }

        void finish() {
            if (closed) return;
            closed = true;
            sources.remove(this);
            if (sources.isEmpty() && passing != null) {
                passing.cancel(false);
                passing = null;
            }
            guard(this, this::end);
        }

        @Override
        public boolean gone() {
            return gone;
        }

        @Override
        public void close() {
            waitFor(this::finish);
        }
    }

    private final ScheduledThreadPoolExecutor worker = new ScheduledThreadPoolExecutor(1, this::thread);
    private volatile Thread thread;
    // From here on only for the worker.
    private final List<Source> sources = new ArrayList<>();
    private final Map<String, String> names = new HashMap<>();
    private Clock clock;
    private Reader reader;
    private ScheduledFuture<?> passing;
    private long looked;

    WindowsSounds() throws IOException {
        int build = Windows.build();
        if (build < OLDEST_BUILD) throw new IOException("Windows is too old for it: build " + build);
        try {
            ask(() -> {
                tryOut();
                clock = new Clock();
                reader = new Reader(clock);
                return null;
            });
        } catch (Throwable e) {
            worker.shutdown();
            throw e;
        }
    }

    /** The only way to know whether it works here. This process will do. */
    private static void tryOut() throws IOException {
        try (Arena arena = Arena.ofConfined(); Com client = Activation.client((int) ProcessHandle.current().pid())) {
            Stream.initialize(client, Stream.LOOPBACK, arena);
        } catch (Com.Refused e) {
            // Some may be plugged in later.
            if (e.result != NO_SPEAKERS) throw e;
        }
    }

    private Thread thread(Runnable work) {
        thread = new Thread(() -> {
            int entered = Windows.enter();
            try {
                work.run();
            } finally {
                if (entered >= 0) Windows.leave();
            }
        }, "Gooseify app sounds");
        thread.setDaemon(true);
        return thread;
    }

    @Override
    public List<App> playing() {
        try {
            return ask(this::list);
        } catch (IOException e) {
            LOG.debug("Can't tell which apps play sound", e);
            return List.of();
        }
    }

    @Override
    public Capture capture(App app, Listener listener) throws IOException {
        return ask(() -> {
            Look look = look();
            Source source = new Source(app.id(), listener);
            Set<Integer> wanted = look.of(app.id(), Set.of());
            // It may have been quiet for long enough for Windows to forget that it plays sound.
            if (wanted.isEmpty()) wanted = look.of(app.id(), Set.of(app.pid()));
            if (wanted.isEmpty())
                throw new IOException(app.name() + (app.id().equals(look.processes.id(app.pid())) ? " can't be told apart from an app it started" : " isn't running any more"));
            return begin(source, wanted);
        });
    }

    @Override
    public Capture microphone(Listener listener) throws IOException {
        return ask(() -> {
            try {
                return begin(new Source(null, listener), Set.of(0));
            } catch (Com.Refused e) {
                throw new IOException(switch (e.result) {
                    case DENIED -> "Windows doesn't let the game use the microphone. You can allow it in Windows' settings, under Privacy, Microphone";
                    case NOT_FOUND -> "There's no microphone";
                    case TAKEN -> "Another app has the microphone to itself";
                    default -> e.getMessage();
                }, e);
            }
        });
    }

    private Source begin(Source source, Set<Integer> pids) throws IOException {
        try {
            for (int pid : pids) source.listen(pid);
        } catch (Throwable e) {
            List.copyOf(source.streams).forEach(source::drop);
            if (e instanceof Com.Refused refused && refused.result == NO_SPEAKERS) throw new IOException("There's nothing that plays sound", e);
            throw e;
        }
        sources.add(source);
        if (passing == null) passing = worker.scheduleWithFixedDelay(this::pass, PASS, PASS, TimeUnit.MILLISECONDS);
        return source;
    }

    private void pass() {
        for (Source source : List.copyOf(sources)) if (!source.gone) guard(source, source::pass);
        long now = System.nanoTime();
        if (now - looked < TimeUnit.MILLISECONDS.toNanos(LOOK)) return;
        looked = now;
        clock.measure();
        List<Source> apps = sources.stream().filter(source -> source.id != null && !source.gone).toList();
        if (apps.isEmpty()) return;
        try {
            Look look = look();
            for (Source app : apps) guard(app, () -> app.look(look));
        } catch (IOException | RuntimeException e) {
            // Windows' sound service may be starting again. Then what was opened with the old one is over.
            LOG.debug("Can't tell which processes apps have", e);
            for (Source app : apps) if (app.streams.isEmpty()) guard(app, app::end);
        }
    }

    /** What goes wrong with one, in its listener for instance, ends only that one. */
    private void guard(Source source, Runnable work) {
        try {
            work.run();
        } catch (Throwable e) {
            LOG.warn("Recording {} went wrong", source.id == null ? "the microphone" : source.id, e);
            List.copyOf(source.streams).forEach(source::drop);
            source.gone = true;
        }
    }

    private List<App> list() throws IOException {
        Look look = look();
        Map<String, App> apps = new TreeMap<>();
        for (int pid : look.playing) {
            String id = look.processes.id(pid);
            if (id == null || apps.containsKey(id) || look.of(id, Set.of()).isEmpty()) continue;
            String exe = Windows.exe(pid);
            if (exe != null) apps.put(id, new App(id, names.computeIfAbsent(exe, path -> AppName.of(path, Windows.description(path))), pid));
        }
        return apps.values().stream().sorted(Comparator.comparing(App::name, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    private static Com devices(Arena arena) throws IOException {
        MemorySegment out = arena.allocate(ADDRESS);
        Com.check(Windows.devices(out), "Windows has no sound here");
        return new Com(Com.Kind.DEVICES, out);
    }

    private static Com defaultMicrophone() throws IOException {
        try (Arena arena = Arena.ofConfined(); Com devices = devices(arena)) {
            MemorySegment out = arena.allocate(ADDRESS);
            if (devices.call(DEFAULT_DEVICE, RECORDS, FOR_CALLS, out) < 0)
                Com.check(devices.call(DEFAULT_DEVICE, RECORDS, FOR_ALL, out), "There's no microphone");
            try (Com device = new Com(Com.Kind.DEVICE, out)) {
                return activate(device, Com.Kind.CLIENT, out);
            }
        }
    }

    private static Com activate(Com device, Com.Kind kind, MemorySegment out) throws IOException {
        Com.check(device.call(ACTIVATE, kind.id, ANY_PLACE, MemorySegment.NULL, out), "Windows can't use this sound device");
        return new Com(kind, out);
    }

    private static Look look() throws IOException {
        Set<Integer> sounding = new LinkedHashSet<>(), playing = new LinkedHashSet<>();
        try (Arena arena = Arena.ofConfined(); Com devices = devices(arena)) {
            MemorySegment out = arena.allocate(ADDRESS), number = arena.allocate(JAVA_INT);
            // All of them: many people send Discord to a headset and the rest to the speakers.
            Com.check(devices.call(LIST_DEVICES, PLAYS, IN_USE, out), "Windows doesn't say which speakers there are");
            try (Com list = new Com(Com.Kind.DEVICE_LIST, out)) {
                for (int i = 0, count = count(list, number); i < count; i++) {
                    if (list.call(ITEM, i, out) < 0) continue;
                    try (Com device = new Com(Com.Kind.DEVICE, out); Com sessions = activate(device, Com.Kind.SESSIONS, out)) {
                        look(sessions, out, number, sounding, playing);
                    } catch (IOException e) {
                        // One that was pulled out just now. The others still count.
                        LOG.debug("Can't tell what plays on a device", e);
                    }
                }
            }
        }
        return new Look(Windows.processes(), sounding, playing);
    }

    private static void look(Com sessions, MemorySegment out, MemorySegment number, Set<Integer> sounding, Set<Integer> playing) throws IOException {
        Com.check(sessions.call(LIST_SESSIONS, out), "Windows doesn't say what plays");
        try (Com list = new Com(Com.Kind.SESSION_LIST, out)) {
            for (int i = 0, count = count(list, number); i < count; i++) {
                if (list.call(ITEM, i, out) < 0) continue;
                try (Com plain = new Com(Com.Kind.UNKNOWN, out); Com session = plain.as(Com.Kind.SESSION, "Windows doesn't say who plays")) {
                    if (session.call(STATE, number) < 0) continue;
                    int state = number.get(JAVA_INT, 0);
                    // Process 0 stands for Windows' own sounds.
                    if (state == EXPIRED || session.call(PROCESS, number) < 0 || number.get(JAVA_INT, 0) == 0) continue;
                    sounding.add(number.get(JAVA_INT, 0));
                    if (state == ACTIVE) playing.add(number.get(JAVA_INT, 0));
                }
            }
        }
    }

    private static int count(Com list, MemorySegment number) throws IOException {
        Com.check(list.call(COUNT, number), "Windows doesn't say how many there are");
        return number.get(JAVA_INT, 0);
    }

    /** Has the worker do it, and waits for as long as that takes, as what it opens has to end up with somebody. */
    private <T> T ask(Callable<T> work) throws IOException {
        try {
            FutureTask<T> asked = new FutureTask<>(work);
            // A listener may ask as well, and it's on the worker already.
            if (Thread.currentThread() == thread) asked.run();
            else worker.execute(asked);
            boolean interrupted = false;
            while (true) {
                try {
                    T done = asked.get();
                    if (interrupted) Thread.currentThread().interrupt();
                    return done;
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        } catch (RejectedExecutionException e) {
            throw new IOException("It has been closed", e);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof IOException known ? new IOException(known.getMessage(), known) : new IOException("Something went wrong with Windows' sound", e.getCause());
        }
    }

    /** Doesn't wait for ever, as somebody closing it may have what the listener waits for. */
    private void waitFor(Runnable work) {
        if (Thread.currentThread() == thread) {
            work.run();
            return;
        }
        boolean interrupted = Thread.interrupted();
        try {
            worker.submit(work).get(PATIENCE, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            interrupted = true;
        } catch (RejectedExecutionException | TimeoutException e) {
            // Closed already, or it will be once the listener returns.
        } catch (ExecutionException e) {
            LOG.warn("Can't stop recording an app", e.getCause());
        }
        if (interrupted) Thread.currentThread().interrupt();
    }

    @Override
    public void close() {
        waitFor(() -> {
            for (Source source : List.copyOf(sources)) source.finish();
            if (reader != null) reader.end();
            reader = null;
        });
        worker.shutdown();
    }
}
