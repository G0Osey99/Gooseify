package dev.gooseify.core.stats;

import com.google.gson.JsonElement;
import dev.gooseify.core.Clock;
import dev.gooseify.core.Settings;
import dev.gooseify.core.net.Http;
import dev.gooseify.core.stats.PlayerStats.State;
import dev.gooseify.core.util.Store;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * Stats and tags for players. Every method but {@link #lookupNow} and {@link #close} returns at once: the work goes to
 * the executor. {@link #tick} must be called regularly.
 */
public final class Hypixel implements AutoCloseable {
    /** Lobby players are looked up before people who only spoke in chat. */
    public enum Priority { LOBBY, CHAT }

    /** A player in your game, with the tab list's UUID ("" if unknown, undashed). */
    public record Seen(String name, String uuid) {
        /** Whether that's a real account's UUID. */
        public boolean account() { return PlayerLookup.accountUuid(uuid); }
    }

    private static final long WANTED_MS = 5000, TAGS_AGAIN_MS = 60_000, TAGS_GOOD_MS = 30 * 60_000;
    private static final int QUIET_TRIES = 2; // failures of a service that's down before a player shows an error

    private record Retry(int tries, long at) {}
    private record TagsAsked(long at, long allAt, int services) {}

    private final Clock clock;
    private final Supplier<Settings> settings;
    private final Executor executor;
    private final KeyGuard keys;
    private final RateLimit rate;
    private final PlayerLookup lookups;
    private final StatsCache cache;
    private final LookupQueue queue;
    private final TagServices services;
    private final Map<String, Retry> retries = new ConcurrentHashMap<>();
    private final Map<String, TagsAsked> tagsAsked = new ConcurrentHashMap<>();
    private final Map<String, Long> wanted = new ConcurrentHashMap<>();
    private final Map<String, String> lobbyUuids = new ConcurrentHashMap<>();
    private volatile boolean closed;
    private String ownName = "", ownUuid = "";
    private volatile Seen account = new Seen("", "");

    public Hypixel(Clock clock, Http http, Store store, Supplier<Settings> settings, Executor executor) {
        this.clock = clock;
        this.settings = settings;
        this.executor = executor;
        this.keys = new KeyGuard(clock);
        this.rate = new RateLimit(clock);
        this.lookups = new PlayerLookup(clock, http, keys, rate);
        this.cache = new StatsCache(clock, store);
        this.queue = new LookupQueue(clock);
        this.services = new TagServices(clock, http, settings, executor, cache, this::wanted, queue::lobbyBusy, this::notAsked);
        executor.execute(cache::load);
        checkSettings();
    }

    /** What is known now. Never asked for: {@code requested} is false. */
    public PlayerStats get(String name) {
        PlayerStats s = cache.get(name);
        return s != null ? s : PlayerStats.blank(name, State.PENDING).unrequested();
    }

    public void request(String name, Priority priority) {
        checkSettings();
        enqueue(name, priority);
        pump();
    }

    /** The account you play with, by the client's own word. uuid: "" if it isn't a real one. */
    public void setAccount(String name, String uuid) {
        Seen you = new Seen(name, uuid.replace("-", ""));
        account = you.account() ? you : new Seen("", "");
    }

    private boolean isYou(String name) { return !account.name().isEmpty() && account.name().equalsIgnoreCase(name); }

    /** The players of your game. */
    public void setLobby(List<Seen> players) {
        checkSettings();
        long given = players.stream().filter(p -> !p.uuid().isEmpty()).count();
        long accounts = players.stream().filter(p -> PlayerLookup.accountUuid(p.uuid())).count();
        lobbyUuids.clear();
        // Nicks are a few players at most. If most UUIDs look made up, it's the list that is odd: go by names.
        if (accounts * 2 >= given) {
            players.stream().filter(p -> !p.uuid().isEmpty())
                    .forEach(p -> lobbyUuids.put(StatsCache.key(p.name()), p.uuid()));
        }
        players.forEach(p -> enqueue(p.name(), Priority.LOBBY));
        pump();
    }

    public void leaveLobby() {
        lobbyUuids.clear();
        wanted.clear();
        queue.leaveLobby().forEach(cache::forgetPending);
    }

    /** Forget what was found (or failed) and look again. */
    public void retry(String name) {
        cache.remove(name);
        retries.remove(StatsCache.key(name));
        request(name, Priority.LOBBY);
    }

    public void clearCache() {
        retries.clear();
        tagsAsked.clear();
        executor.execute(cache::clear);
    }

    public void tick() {
        checkSettings();
        pump();
        services.pump();
        if (cache.saveDue() && queue.idle()) executor.execute(cache::save);
    }

    public Health health() { return keys.health(); }

    public boolean keyRefused() { return keys.state() == KeyGuard.State.REFUSED; }
    public boolean keyMissing() { return keys.state() == KeyGuard.State.MISSING; }

    public List<TagServices.Status> serviceStatus() { return services.status(); }

    /** The names of the tag services among these bits, as in {@code PlayerStats.tagState()}. */
    public static String serviceNames(int bits) { return TagServices.names(bits); }

    /** stats and Hypixel's "player" object, for quests. */
    public record Fresh(PlayerStats stats, JsonElement player) {}

    /** A lookup past the cache, on the calling thread (Session Stats). */
    public Fresh lookupNow(String name) {
        checkSettings();
        var answer = lookup(name, knownUuid(name));
        // Your own UUID, once known, so refreshes don't ask Mojang every time.
        if (answer.stats().resolved()) remember(name, answer.stats().uuid());
        return new Fresh(answer.stats(), answer.player());
    }

    private synchronized String knownUuid(String name) { return ownName.equals(name) ? ownUuid : ""; }

    private synchronized void remember(String name, String uuid) {
        ownName = name;
        ownUuid = uuid;
    }

    @Override
    public void close() {
        closed = true;
        cache.save();
    }

    private void checkSettings() {
        if (!keys.update(settings.get().hypixelKey())) return;
        rate.reset();
        retries.clear();
    }

    private boolean wanted(String name) {
        Long at = wanted.get(StatsCache.key(name));
        return at != null && clock.millis() - at < WANTED_MS;
    }

    private void notAsked(String name, int bits) {
        String key = StatsCache.key(name);
        tagsAsked.computeIfPresent(key, (k, a) -> new TagsAsked(a.at(), a.allAt(), a.services() & ~bits));
        cache.update(name, s -> clearPending(s, bits));
    }

    private static PlayerStats clearPending(PlayerStats s, int bits) {
        var t = s.tagState();
        return s.withTagState(new PlayerStats.TagState(t.tags(), t.pending() & ~bits, t.failed(), t.extrasFailed()));
    }

    private void enqueue(String name, Priority priority) {
        String key = StatsCache.key(name);
        if (priority == Priority.LOBBY) {
            queue.promote(name);
            wanted.put(key, clock.millis());
        }
        PlayerStats s = forgetIfSomeoneElse(name, key);
        if (s == null) {
            boolean usable = keys.usable();
            if (usable) queue.add(name, priority);
            cache.put(PlayerStats.blank(name, usable ? State.PENDING : State.NO_KEY));
        } else if (due(name, s)) {
            if (s.state() == State.NO_KEY) cache.update(name, p -> p.withOutcome(State.PENDING, "", false));
            queue.add(name, priority);
        } else if (s.state() == State.OK && !s.uuid().isEmpty()) {
            askTags(name, s, priority);
        }
    }

    // Looked up by name before, and the tab list says it's someone else: that was the account the nick matches, or
    // the other way round.
    private PlayerStats forgetIfSomeoneElse(String name, String key) {
        PlayerStats s = cache.get(name);
        String tab = lobbyUuids.get(key);
        // Your own name was never a nick.
        boolean other = isYou(name) ? s != null && s.state() == State.NICKED
                : s != null && tab != null && s.resolved() && !s.uuid().equals(tab) && !s.tabUuid().equals(tab);
        if (!other || !keys.usable()) return s;
        cache.remove(name);
        retries.remove(key);
        tagsAsked.remove(key);
        return null;
    }

    private boolean due(String name, PlayerStats s) {
        if (!keys.usable()) return false;
        if (s.state() == State.NO_KEY) return true; // there's a key now
        if (queue.pending(name) || (s.resolved() && cache.fresh(s))) return false;
        Retry r = retries.get(StatsCache.key(name));
        return r == null || clock.millis() >= r.at();
    }

    // From the disk cache the tag services haven't been asked yet; or one couldn't answer.
    private void askTags(String name, PlayerStats s, Priority priority) {
        String key = StatsCache.key(name);
        long now = clock.millis();
        TagsAsked a = tagsAsked.getOrDefault(key, new TagsAsked(Long.MIN_VALUE / 2, Long.MIN_VALUE / 2, 0));
        int ask = now - a.allAt() >= TAGS_GOOD_MS ? ~0 : ~a.services();
        if (now - a.at() >= TAGS_AGAIN_MS) ask |= (s.tagState().failed() | s.tagState().extrasFailed()) & ~s.tagState().pending();
        if ((ask & TagServices.ALL) == 0) return;
        tagsAsked.put(key, new TagsAsked(now, ask == ~0 ? now : a.allAt(), ~0));
        services.enqueue(name, s.uuid(), ask, priority == Priority.LOBBY);
    }

    private void pump() {
        if (closed) return;
        queue.expire().forEach(cache::forgetPending);
        while (!rate.exhausted()) {
            var job = queue.take(rate::chatMayAsk);
            if (job.isEmpty()) return;
            executor.execute(() -> run(job.get()));
        }
    }

    private void run(LookupQueue.Job job) {
        PlayerLookup.Answer answer = null;
        try {
            answer = lookup(job.name(), lobbyUuids.getOrDefault(StatsCache.key(job.name()), ""));
        } catch (RuntimeException e) {
            keys.trouble("unexpected reply");
        }
        PlayerStats s = answer != null ? answer.stats()
                : PlayerStats.blank(job.name(), State.PENDING).withOutcome(State.ERROR, "unexpected reply", false);
        finish(job, s, answer == null ? keys.key() : answer.key());
        pump();
        services.pump();
    }

    private PlayerLookup.Answer lookup(String name, String tabUuid) {
        Seen you = account;
        return isYou(name) ? lookups.lookupAccount(new Seen(name, you.uuid())) : lookups.lookup(name, tabUuid);
    }

    private void finish(LookupQueue.Job job, PlayerStats s, String usedKey) {
        boolean again = s.error().equals(PlayerLookup.RATE_LIMITED);
        // An answer to the old key says nothing about the new one.
        again |= (s.state() == State.ERROR || s.state() == State.NO_KEY) && !usedKey.equals(keys.key());
        boolean resolved = !again && s.state() == State.OK && !s.uuid().isEmpty();
        if (!again) store(job.name(), s);
        if (resolved) {
            long now = clock.millis();
            tagsAsked.put(StatsCache.key(job.name()), new TagsAsked(now, now, ~0));
            services.enqueue(job.name(), s.uuid(), ~0, job.priority() == Priority.LOBBY);
        }
        queue.done(job);
        if (again) {
            if (s.error().equals(PlayerLookup.RATE_LIMITED)) queue.hold(1000);
            queue.add(job.name(), job.priority());
        }
    }

    private void store(String name, PlayerStats found) {
        String key = StatsCache.key(name);
        PlayerStats s = found;
        if (s.state() == State.ERROR) {
            s = scheduleRetry(key, s);
        } else {
            retries.remove(key);
        }
        PlayerStats old = cache.get(name);
        // A refresh that didn't work out: stats that are a bit old beat none.
        if (!s.resolved() && old != null && old.resolved()) return;
        cache.put(old != null && !s.uuid().isEmpty() && old.uuid().equals(s.uuid()) ? keepExtras(old, s) : s);
    }

    // 5 s, 15 s, 45 s... up to 5 minutes. A service that's down usually comes back within seconds: 2 s, 4 s,
    // 8 s... up to 30, and the first two failures still show as loading.
    private PlayerStats scheduleRetry(String key, PlayerStats s) {
        int tries = retries.containsKey(key) ? retries.get(key).tries() : 0;
        long most = s.serviceDown() ? 30_000 : 300_000, wait = s.serviceDown() ? 2000 : 5000;
        for (int i = 0; i < tries && wait < most; ++i) wait *= s.serviceDown() ? 2 : 3;
        retries.put(key, new Retry(tries + 1, clock.millis() + Math.min(wait, most)));
        return s.serviceDown() && tries < QUIET_TRIES ? s.withOutcome(State.PENDING, s.error(), true) : s;
    }

    // A fresh Hypixel lookup of the same player keeps what the other services found.
    private static PlayerStats keepExtras(PlayerStats old, PlayerStats s) {
        var had = old.extras();
        boolean streak = s.overall().winstreak() < 0 && had.winstreakFromBordic();
        var extras = new PlayerStats.Extras(had.monthlyFinals(), had.monthlyFinalDeaths(), had.pingAvg(), had.pingMin(),
                had.pingMax(), had.pingDay(), streak, streak && had.winstreakApprox());
        var record = streak ? s.overall().withWinstreak(old.overall().winstreak()) : s.overall();
        return s.withOverall(record, extras).withTagState(old.tagState());
    }
}
