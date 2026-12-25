package dev.gooseify.core.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.gooseify.core.Clock;
import dev.gooseify.core.data.LiveCounts.Counts;
import dev.gooseify.core.data.SessionView.GameTime;
import dev.gooseify.core.stats.Baselines;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.Hypixel;
import dev.gooseify.core.stats.PlayerStats;
import dev.gooseify.core.util.Json;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Your own numbers since the session started. Off until enabled: nothing is asked of Hypixel. {@link #tick} starts
 * refreshes: every 90 s, and a few seconds after {@link #refresh}.
 */
public final class Session {
    private static final long REFRESH_SEC = 90, AFTER_EVENT_SEC = 5, RESUME_WITHIN_SEC = 2 * 3600;
    private static final int MODES = GameMode.values().length;

    private final Clock clock;
    private final Executor executor;
    private final Hypixel hypixel;
    private final SessionFile file;
    private final Consumer<JsonElement> quests;

    private boolean on, haveBase, busy, uncounted;
    private String self = "", listedAs = "", status = "waiting for your username";
    private PlayerStats base, current;
    private long startedAt, lastFetch, lastOk, refreshAt, timingSince; // unix seconds; timingSince: millis
    private LiveCounts counts = new LiveCounts();
    private final List<GameTime> time = new ArrayList<>(Collections.nCopies(MODES, GameTime.NONE));
    private GameMode timing;

    public Session(Clock clock, Executor executor, Hypixel hypixel, SessionFile file, Consumer<JsonElement> quests) {
        this.clock = clock;
        this.executor = executor;
        this.hypixel = hypixel;
        this.file = file;
        this.quests = quests;
    }

    public synchronized void enable(boolean enable) {
        if (on == enable) return;
        on = enable;
        // Off for as long as it takes to end a session: what you did meanwhile isn't part of a new one.
        if (on && haveBase && clock.epochSeconds() - lastOk > RESUME_WITHIN_SEC) startOver();
    }

    /** Your username; another one starts another session. */
    public synchronized void setSelf(String name) {
        if (self.equals(name)) return;
        self = listedAs = name;
        startOver();
    }

    public synchronized String self() { return self; }

    /** What this server calls you, which is a nick if you use one. */
    public synchronized void setListedAs(String name) { listedAs = name; }

    public synchronized String listedAs() { return listedAs; }

    // The next numbers from Hypixel start a session, or continue a recent one.
    private void startOver() {
        haveBase = false;
        counts = new LiveCounts();
        Collections.fill(time, GameTime.NONE);
        timing = null;
        lastFetch = 0;
        status = "loading your stats";
    }

    /** Hypixel saves stats shortly after a game ends. */
    public synchronized void refresh() {
        refreshAt = clock.epochSeconds() + AFTER_EVENT_SEC;
    }

    /** A new session from the latest numbers. */
    public synchronized void reset() {
        if (!haveBase) return;
        base = Baselines.withCounts(current, counts.now());
        startedAt = clock.epochSeconds();
        Collections.fill(time, GameTime.NONE);
        save();
    }

    public synchronized void gameStarted() {
        if (!uncounted) counts.gameStarted(clock.epochSeconds());
    }

    public synchronized void leftServer() {
        counts.leftServer(clock.epochSeconds());
        uncounted = false;
    }

    /** This server's game is a Dream or a private one. */
    public synchronized void doesNotCount() {
        if (uncounted) return;
        uncounted = true;
        counts.doesNotCount();
        timing = null;
    }

    public synchronized void startClock(GameMode mode) {
        if (uncounted) return;
        timing = mode;
        timingSince = clock.millis();
    }

    /** The game is over for you. Only the first call after a start does anything. */
    public synchronized void stopClock() {
        if (timing == null) return;
        int i = timing.ordinal();
        time.set(i, time.get(i).plus(1, (clock.millis() - timingSince) / 1000));
        timing = null;
        if (haveBase) save();
    }

    public synchronized void count(LiveCounts.Event e) {
        counts.count(e);
    }

    public void tick() {
        synchronized (this) {
            long now = clock.epochSeconds();
            boolean due = lastFetch == 0 || now - lastFetch >= REFRESH_SEC || (refreshAt != 0 && now >= refreshAt);
            if (!on || self.isEmpty() || busy || !due) return;
            busy = true;
            lastFetch = now;
            refreshAt = 0;
        }
        executor.execute(this::fetch);
    }

    private void fetch() {
        try {
            String name = self();
            long askedAt = clock.epochSeconds();
            var fresh = hypixel.lookupNow(name);
            if (fresh.stats().state() == PlayerStats.State.OK && self().equals(name)) {
                quests.accept(Json.get(fresh.player(), "quests"));
            }
            var saved = file.read(); // outside the lock: may wait
            synchronized (this) {
                // You may have switched accounts while this was on its way.
                if (self.equals(name)) take(fresh.stats(), askedAt, saved.map(s -> s.get(name)).orElse(null));
            }
        } finally {
            synchronized (this) {
                busy = false;
            }
        }
    }

    private void take(PlayerStats s, long askedAt, JsonElement saved) {
        if (s.state() != PlayerStats.State.OK) {
            status = failureText(s);
            if (s.state() == PlayerStats.State.NO_KEY) lastFetch = 0; // retry as soon as a key is saved
            return;
        }
        if (empty(s)) {
            if (!haveBase) status = "Hypixel has no stats for you yet";
            return;
        }
        if (!haveBase) begin(s, saved);
        current = s;
        var o = s.overall();
        counts.fetched(new Counts(o.finals(), o.finalDeaths(), o.beds(), o.bedsLost()), askedAt);
        // A session reset in the middle of a miscounted game started from numbers that were too high.
        base = Baselines.clamp(base, counts.now());
        lastOk = clock.epochSeconds();
        status = "";
        save();
    }

    private static String failureText(PlayerStats s) {
        if (s.state() != PlayerStats.State.NO_KEY) return "couldn't load stats: " + s.error();
        return s.error().isEmpty() ? "add your Hypixel API key in the menu" : "Hypixel refused your API key; check it in the menu";
    }

    // Hypixel now and then answers without a player's stats. Taken for real, everything you've ever done would count
    // as done since.
    private static boolean empty(PlayerStats s) {
        var o = s.overall();
        return (o.finals() | o.finalDeaths() | o.wins() | o.losses() | o.beds() | o.bedsLost()) == 0
                && none(s.sky().all()) && none(s.duels().of(0));
    }

    private static boolean none(dev.gooseify.core.stats.GameRecord r) {
        return (r.wins() | r.losses() | r.kills() | r.deaths()) == 0;
    }

    // Continues a session saved before, if it's recent enough, or starts one.
    private void begin(PlayerStats now, JsonElement saved) {
        haveBase = true;
        boolean recent = saved != null && clock.epochSeconds() - Json.whole(saved, "lastSeen") <= RESUME_WITHIN_SEC
                && Json.get(saved, "base").isJsonObject();
        if (!recent) {
            base = now;
            startedAt = clock.epochSeconds();
            return;
        }
        base = Baselines.read(Json.get(saved, "base"), now);
        startedAt = Json.has(saved, "startedAt") ? Json.whole(saved, "startedAt") : clock.epochSeconds();
        for (GameMode mode : GameMode.values()) {
            var t = Json.get(Json.get(saved, "time"), mode.id());
            // One may have finished before this was read.
            int i = mode.ordinal();
            time.set(i, time.get(i).plus(Math.max(0, Json.integer(t, "games", 0)), Math.max(0, Json.whole(t, "seconds"))));
        }
    }

    private void save() {
        JsonObject times = new JsonObject();
        for (GameMode mode : GameMode.values()) {
            var t = time.get(mode.ordinal());
            times.add(mode.id(), Json.object("games", t.games(), "seconds", t.seconds()));
        }
        file.put(self, Json.object("startedAt", startedAt, "lastSeen", clock.epochSeconds(), "base", Baselines.write(base), "time", times));
        executor.execute(file::flush);
    }

    public synchronized SessionView view() {
        if (!haveBase) return new SessionView(false, status, 0, -1, false, null, null, List.copyOf(time), uncounted);
        long now = clock.epochSeconds();
        return new SessionView(true, status, now - startedAt, lastOk != 0 ? now - lastOk : -1, counts.inGame(), current,
                Baselines.since(base, current, counts.now()), List.copyOf(time), uncounted);
    }
}
