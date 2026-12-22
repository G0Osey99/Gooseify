package dev.gooseify.core.stats;

import dev.gooseify.core.Clock;
import dev.gooseify.core.Settings;
import dev.gooseify.core.net.Http;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** The queues for the tag and extra-figure services: batches, pacing, refused keys. Never blocks. */
public final class TagServices {
    /** ok, failed: players asked about. lastError: "" if the last request worked. */
    public record Status(String name, boolean on, int ok, int failed, String lastError, Health health) {}

    static final int ALL = 63;
    private static final long REFUSED_MS = 10 * 60_000, LOBBY_WAIT_MS = 600, RETRY_MS = 10_000;

    private record Job(String name, String uuid, boolean lobby, boolean alone) {}

    // One service's queue. Guarded by itself.
    private static final class Lane {
        final Provider provider;
        final ArrayDeque<Job> queue = new ArrayDeque<>();
        boolean busy;
        long nextAt, waitingSince = -1, refusedUntil, answeredAt = -1;
        int applied, ok, failed;
        String lastError = "", signature;

        Lane(Provider provider) {
            this.provider = provider;
        }
    }

    private final Clock clock;
    private final Http http;
    private final Supplier<Settings> settings;
    private final Executor executor;
    private final StatsCache cache;
    private final Predicate<String> wanted;
    private final BooleanSupplier lobbyBusy;
    private final BiConsumer<String, Integer> notAsked;
    private final List<Lane> lanes;
    private int keysSaved;

    TagServices(Clock clock, Http http, Supplier<Settings> settings, Executor executor, StatsCache cache,
            Predicate<String> wanted, BooleanSupplier lobbyBusy, BiConsumer<String, Integer> notAsked) {
        this.clock = clock;
        this.http = http;
        this.settings = settings;
        this.executor = executor;
        this.cache = cache;
        this.wanted = wanted;
        this.lobbyBusy = lobbyBusy;
        this.notAsked = notAsked;
        this.lanes = Provider.all(clock).stream().map(Lane::new).toList();
        this.keysSaved = settings.get().keysSaved();
        lanes.forEach(l -> l.signature = l.provider.signature(settings.get()));
    }

    static String names(int bits) {
        List<String> out = new ArrayList<>();
        for (Provider p : Provider.all(Clock.system())) if ((bits & p.bit() & ~Provider.EXTRAS) != 0) out.add(p.name());
        return String.join(", ", out);
    }

    void enqueue(String name, String uuid, int services, boolean lobby) {
        Settings s = settings.get();
        for (Lane lane : lanes) {
            if ((services & lane.provider.bit()) != 0 && lane.provider.active(s)) add(lane, new Job(name, uuid, lobby, false));
        }
    }

    private void add(Lane lane, Job job) {
        // Marked before it's queued, so the answer can't come first.
        if ((lane.provider.bit() & Provider.EXTRAS) == 0) mark(job, lane.provider.bit());
        boolean refused;
        synchronized (lane) {
            refused = clock.millis() < lane.refusedUntil;
            boolean queued = lane.queue.stream().anyMatch(j -> j.uuid().equals(job.uuid()));
            if (queued && job.lobby()) promote(lane, job.uuid());
            if (!queued && !refused) lane.queue.add(job);
        }
        if (refused) close(lane.provider, job, Provider.Result.BAD_KEY);
    }

    private static void promote(Lane lane, String uuid) {
        List<Job> all = new ArrayList<>(lane.queue);
        lane.queue.clear();
        all.forEach(j -> lane.queue.add(j.uuid().equals(uuid) ? new Job(j.name(), j.uuid(), true, j.alone()) : j));
    }

    private void mark(Job job, int bit) {
        cache.update(job.name(), job.uuid(), s -> {
            var t = s.tagState();
            return s.withTagState(new PlayerStats.TagState(t.tags(), t.pending() | bit, t.failed() & ~bit, t.extrasFailed()));
        });
    }

    // A job is over (or will be retried): if the service never answered, say so.
    private void close(Provider p, Job job, Provider.Result r) {
        cache.update(job.name(), job.uuid(), s -> s.withTagState(closed(s.tagState(), p.bit(), r)));
    }

    private static PlayerStats.TagState closed(PlayerStats.TagState t, int bit, Provider.Result r) {
        boolean good = r == Provider.Result.OK || r == Provider.Result.SKIP, retry = r == Provider.Result.RETRY;
        if ((bit & Provider.EXTRAS) != 0) {
            int failed = good ? t.extrasFailed() & ~bit : retry ? t.extrasFailed() : t.extrasFailed() | bit;
            return new PlayerStats.TagState(t.tags(), t.pending(), t.failed(), failed);
        }
        if ((t.pending() & bit) == 0) return t;
        int failed = r == Provider.Result.SKIP ? t.failed() : t.failed() | bit;
        return new PlayerStats.TagState(t.tags(), retry ? t.pending() : t.pending() & ~bit, failed, t.extrasFailed());
    }

    /** Sends what is due. */
    void pump() {
        applySettings();
        for (Lane lane : lanes) pump(lane);
    }

    private void pump(Lane lane) {
        List<Job> batch, dropped = new ArrayList<>();
        int applied;
        synchronized (lane) {
            if (lane.busy || lane.queue.isEmpty() || clock.millis() < lane.nextAt || waitingForLobby(lane)) return;
            batch = next(lane, dropped);
            applied = lane.applied;
            lane.busy = !batch.isEmpty();
        }
        dropped.forEach(j -> notAsked.accept(j.name(), lane.provider.bit()));
        if (!batch.isEmpty()) executor.execute(() -> run(lane, batch, applied));
    }

    // A service that takes everyone in one request: wait a moment for the rest of your lobby, or they'd have to wait
    // out the pause after a request with only the first of them.
    private boolean waitingForLobby(Lane lane) {
        if (lane.provider.most() <= 1 || !lobbyBusy.getAsBoolean()) {
            lane.waitingSince = -1;
            return false;
        }
        if (lane.waitingSince < 0) lane.waitingSince = clock.millis();
        return clock.millis() - lane.waitingSince < LOBBY_WAIT_MS;
    }

    // Your lobby first. People from a lobby you've left are dropped.
    private List<Job> next(Lane lane, List<Job> dropped) {
        List<Job> here = new ArrayList<>(), others = new ArrayList<>();
        for (Job j : lane.queue) {
            boolean now = wanted.test(j.name());
            if (j.lobby() && !now) dropped.add(j);
            else (now ? here : others).add(j);
        }
        here.addAll(others);
        lane.queue.clear();
        lane.waitingSince = -1;
        List<Job> batch = new ArrayList<>();
        for (Job j : here) {
            boolean fits = batch.isEmpty() || (batch.size() < lane.provider.most() && !j.alone() && !batch.get(0).alone());
            (fits ? batch : lane.queue).add(j);
        }
        return batch;
    }

    private void run(Lane lane, List<Job> batch, int applied) {
        Provider p = lane.provider;
        Settings keys = settings.get();
        if (!p.active(keys)) {
            batch.forEach(j -> close(p, j, Provider.Result.SKIP));
            finish(lane, 0);
            return;
        }
        long started = clock.millis();
        Provider.Outcome o = fetch(p, batch, keys);
        applySettings();
        // Turned off meanwhile: what it said just now goes, like the rest.
        if (!p.active(settings.get())) batch.forEach(j -> cache.update(j.name(), p::clear));
        List<Job> dropped = settle(lane, batch, o, applied);
        dropped.forEach(j -> close(p, j, Provider.Result.BAD_KEY));
        finish(lane, o.result() == Provider.Result.SKIP ? 0 : pause(p, batch.size(), o, clock.millis() - started));
    }

    private Provider.Outcome fetch(Provider p, List<Job> batch, Settings keys) {
        var targets = batch.stream().map(j -> new Provider.Target(j.name(), j.uuid())).toList();
        try {
            return p.fetch(http, targets, keys, cache);
        } catch (RuntimeException e) {
            return Provider.Outcome.fail("unexpected reply");
        }
    }

    // Returns the jobs a refused key leaves without an answer.
    private List<Job> settle(Lane lane, List<Job> batch, Provider.Outcome o, int applied) {
        Provider.Result r = o.result();
        synchronized (lane) {
            boolean current = lane.applied == applied; // else this was an answer to the old key
            if (r == Provider.Result.BAD_KEY && !current) {
                lane.queue.addAll(batch);
                return List.of();
            }
            if (r != Provider.Result.SPLIT) batch.forEach(j -> close(lane.provider, j, r));
            if (current && r != Provider.Result.SKIP) lane.lastError = o.error();
            return tally(lane, batch, r, current);
        }
    }

    private List<Job> tally(Lane lane, List<Job> batch, Provider.Result r, boolean current) {
        switch (r) {
            case OK -> {
                lane.ok += batch.size();
                if (current) lane.answeredAt = clock.millis();
            }
            case SPLIT, RETRY -> batch.forEach(j -> lane.queue.add(
                    new Job(j.name(), j.uuid(), j.lobby(), j.alone() || r == Provider.Result.SPLIT)));
            case FAIL -> lane.failed += batch.size();
            case BAD_KEY -> {
                lane.failed += batch.size();
                lane.refusedUntil = clock.millis() + REFUSED_MS;
                List<Job> waiting = List.copyOf(lane.queue);
                lane.queue.clear();
                return waiting;
            }
            case SKIP -> {}
        }
        return List.of();
    }

    // The interval is from one request to the next, so the time this one took counts.
    private static long pause(Provider p, int players, Provider.Outcome o, long took) {
        if (o.waitMs() > 0) return o.waitMs();
        if (o.result() == Provider.Result.RETRY) return RETRY_MS;
        return Math.max((long) p.intervalMs() * Math.min(players, 20) - took, 50);
    }

    private void finish(Lane lane, long pause) {
        synchronized (lane) {
            lane.busy = false;
            lane.nextAt = clock.millis() + pause;
        }
    }

    // Asks again the services whose key or options changed, or that refused one and keys were saved since.
    private synchronized void applySettings() {
        Settings s = settings.get();
        boolean saved = s.keysSaved() != keysSaved;
        keysSaved = s.keysSaved();
        int again = 0;
        for (Lane lane : lanes) {
            String signature = lane.provider.signature(s);
            boolean changed = !signature.equals(lane.signature);
            lane.signature = signature;
            synchronized (lane) {
                if (!changed && !(saved && lane.refusedUntil > 0)) continue;
                again |= lane.provider.bit();
                lane.refusedUntil = 0;
                lane.answeredAt = -1;
                lane.lastError = "";
                ++lane.applied;
                if (!lane.provider.active(s)) lane.queue.clear();
            }
            if (!lane.provider.active(s)) forget(lane.provider);
        }
        if (again != 0) {
            int bits = again;
            cache.all().forEach(p -> notAsked.accept(p.name(), bits));
        }
    }

    // Turned off: its data goes.
    private void forget(Provider p) {
        cache.all().forEach(player -> cache.update(player.name(), s -> {
            var t = p.clear(s).tagState();
            return p.clear(s).withTagState(new PlayerStats.TagState(t.tags(), t.pending() & ~p.bit(), t.failed() & ~p.bit(),
                    t.extrasFailed() & ~p.bit()));
        }));
    }

    List<Status> status() {
        Settings s = settings.get();
        return lanes.stream().map(l -> status(l, l.provider.active(s))).toList();
    }

    private Status status(Lane lane, boolean on) {
        synchronized (lane) {
            boolean refused = clock.millis() < lane.refusedUntil;
            Health health = Health.OFF;
            if (on) {
                int ago = lane.answeredAt < 0 ? -1 : (int) ((clock.millis() - lane.answeredAt) / 1000);
                Health.Level level = refused ? Health.Level.REFUSED : !lane.lastError.isEmpty() ? Health.Level.TROUBLE
                        : ago >= 0 ? Health.Level.WORKING : Health.Level.CHECKING;
                health = new Health(level, ago, lane.lastError);
            }
            return new Status(lane.provider.name(), on && !refused, lane.ok, lane.failed, lane.lastError, health);
        }
    }
}
