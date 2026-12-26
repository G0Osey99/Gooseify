package dev.gooseify.core.game;

import dev.gooseify.core.Clock;
import dev.gooseify.core.Effect;
import dev.gooseify.core.Outbox;
import dev.gooseify.core.Settings;
import dev.gooseify.core.data.Backup;
import dev.gooseify.core.data.Encounters;
import dev.gooseify.core.data.GeneratorTimes;
import dev.gooseify.core.data.Heights;
import dev.gooseify.core.data.Notes;
import dev.gooseify.core.data.Quests;
import dev.gooseify.core.data.Session;
import dev.gooseify.core.data.SessionFile;
import dev.gooseify.core.net.Http;
import dev.gooseify.core.net.JdkHttp;
import dev.gooseify.core.net.Updates;
import dev.gooseify.core.parse.ChatLines;
import dev.gooseify.core.parse.Generators;
import dev.gooseify.core.parse.Place;
import dev.gooseify.core.parse.Sidebar;
import dev.gooseify.core.stats.Hypixel;
import dev.gooseify.core.stats.Playing;
import dev.gooseify.core.util.Store;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * The stats engine as the game sees it. Call every method from the client thread, except {@link #snapshot()} and
 * {@link #effects()}, which any thread may use. Nothing here blocks on the network or disk, except {@link #close()}.
 */
public final class GooseifyCore implements AutoCloseable {
    /** prefix: goes in front of the chat line; hover: the text for pointing at it. */
    public record ChatTag(String prefix, String hover) {}

    private final Services services;
    private final Supplier<Settings> settings;
    private final Match match = new Match();
    private final Autoplay autoplay;
    private final Places places;
    private final Lookups lookups;
    private final Alerts alerts;
    private final ChatFlow chat;
    private final TabFlow tab;
    private final ChatTags chatTags;
    private final SnapshotBuilder snapshots;
    private final Quests quests;
    private final Heights heights;
    private final Backup backup;
    private final AutoCloseable owned;
    private long keptFreshAt = Long.MIN_VALUE / 2;
    private volatile Snapshot snapshot;

    /** The real thing: its own HTTP client and virtual threads. folder: where its files go. */
    public static GooseifyCore create(Path folder, Supplier<Settings> settings, String version) {
        JdkHttp http = new JdkHttp(version);
        ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
        return new GooseifyCore(Clock.system(), http, folder, settings, threads, () -> {
            // Let what is running finish briefly, then cut the requests short.
            threads.shutdown();
            threads.awaitTermination(1, TimeUnit.SECONDS);
            http.close();
            threads.awaitTermination(2, TimeUnit.SECONDS);
        });
    }

    public GooseifyCore(Clock clock, Http http, Path folder, Supplier<Settings> settings, Executor executor) {
        this(clock, http, folder, settings, executor, () -> {});
    }

    private GooseifyCore(Clock clock, Http http, Path folder, Supplier<Settings> settings, Executor executor, AutoCloseable owned) {
        this.settings = settings;
        this.owned = owned;
        Store store = new Store(folder);
        Outbox out = new Outbox(clock, settings);
        Hypixel hypixel = new Hypixel(clock, http, store, settings, executor);
        this.quests = new Quests(clock, http);
        this.heights = new Heights(store, executor);
        Session session = new Session(clock, executor, hypixel, new SessionFile(clock, store), quests::update);
        Notes notes = new Notes(clock, store, executor);
        Encounters encounters = new Encounters(clock, store, executor);
        this.backup = new Backup(clock, store, notes, encounters);
        this.services = new Services(clock, settings, out, hypixel, session, notes, encounters);
        this.autoplay = new Autoplay(services, match);
        this.places = new Places(services, match, autoplay);
        this.lookups = new Lookups(services, this::playing, match::gameKey);
        this.alerts = new Alerts(services, match);
        this.chat = new ChatFlow(services, match, places, autoplay, lookups, alerts);
        this.tab = new TabFlow(services, match, lookups);
        this.chatTags = new ChatTags(services, match, this::playing);
        this.snapshots = new SnapshotBuilder(services, match, tab, quests, heights, new GeneratorTimes(store, executor));
        this.snapshot = snapshots.build(playing());
    }

    private Playing playing() { return match.playing(settings.get().bedwarsModeStats()); }

    // ---- what the game feeds in ----

    /** Your username. */
    public void setSelf(String name) { setSelf(name, ""); }

    /** uuid: the account's, or "" if it isn't known. */
    public void setSelf(String name, String uuid) {
        services.hypixel().setAccount(name, uuid);
        services.session().setSelf(name);
    }

    /** Your name on this server, which a nick changes. */
    public void setListedAs(String name) { services.session().setListedAs(name); }

    /** A chat line with its colour codes. tick: the client tick; -1 if read from latest.log. True: hide it. */
    public boolean chat(String line, int tick) { return chat.message(line, tick); }

    /** After the last chat line of a tick. */
    public void chatBatchEnd() { chat.flushJoins(); }

    /** While the game is stalled (loading), join lines arrive together without being a party. */
    public void stalled(boolean stalled) { chat.stalled = stalled; }

    /** The sidebar's lines as formatted by the game, and its title; empty if there is none. Call 1 to 4 times a second. */
    public void sidebar(List<String> lines, String title) {
        Sidebar read = Sidebar.read(lines.stream().map(Sidebar::text).toList(), Sidebar.text(title));
        places.sidebar(read);
        tab.update(read);
        snapshots.sidebar(read);
    }

    /** The whole tab list, before {@link #sidebar}. */
    public void tabList(List<TabEntry> entries) { tab.entries(entries); }

    public void title(String title, String subtitle) { alerts.title(title, subtitle); }

    /** The named armour stands near you, about twice a second in Bed Wars games. */
    public void floatingTexts(List<Generators.FloatingText> texts) { snapshots.floatingTexts(texts, playing()); }

    /** The server wouldn't take your block at this height because of the build limit. */
    public void buildRefused(int y) {
        if (match.place == Place.GAME) heights.refused(playing(), match.map, y);
    }

    /** The server took your block at this height. */
    public void built(int y) {
        if (match.place == Place.GAME) heights.built(playing(), match.map, y);
    }

    /** You joined or left a server some way chat didn't say (disconnect, world change). */
    public void serverChanged() { places.movedTo(""); }

    public void menuOpen(boolean open) { autoplay.setMenuOpen(open); }

    /** What is in the chat box as you press Enter. True: it was /gs, so don't send it. */
    public boolean command(String typed) {
        Optional<String> name = ChatLines.lookupCommand(typed);
        name.ifPresent(lookups::command);
        return name.isPresent();
    }

    /** Once per client tick. */
    public void tick() {
        Settings s = settings.get();
        services.session().enable(s.sessionStats());
        services.hypixel().tick();
        services.session().tick();
        services.notes().tick();
        services.encounters().tick();
        autoplay.tick();
        lookups.tick();
        keepFresh();
        snapshot = snapshots.build(playing());
    }

    // Once a second: everyone in the lobby stays looked up, and games are recorded.
    private void keepFresh() {
        long now = services.clock().millis();
        if (now - keptFreshAt < 1000) return;
        keptFreshAt = now;
        match.players.forEach(n -> services.hypixel().request(n, Hypixel.Priority.LOBBY));
        recordEncounters();
        alerts.taggedPlayers();
    }

    // Each player once known not to be a nick, or unable to be looked up at all.
    private void recordEncounters() {
        // Without the sidebar (reading latest.log), a game server's name has to do.
        boolean playing = match.place == Place.GAME || match.place == Place.PREGAME
                || (match.place == Place.UNKNOWN && ChatLines.isGameServer(match.server));
        if (!playing || match.gameKey().isEmpty()) return;
        var met = match.players.stream().map(services.hypixel()::get)
                .filter(s -> s.state() != dev.gooseify.core.stats.PlayerStats.State.PENDING
                        && s.state() != dev.gooseify.core.stats.PlayerStats.State.NICKED)
                .map(s -> new Hypixel.Seen(s.name(), s.state() == dev.gooseify.core.stats.PlayerStats.State.OK ? s.uuid() : ""))
                .toList();
        services.encounters().record(met, match.gameKey(), services.session().self(), match.mode);
    }

    // ---- what the game reads ----

    public Snapshot snapshot() { return snapshot; }

    /** Chat lines to show or send and notifications, each given once. Drain every tick. */
    public List<Effect> effects() { return services.out().drain(); }

    /** The sender of a chat line that should get a tag; then poll {@link #chatTag} for up to 20 s. */
    public Optional<String> chatTagSender(String line) { return chatTags.sender(line); }

    /** Empty while they're still being looked up. */
    public Optional<ChatTag> chatTag(String name) { return chatTags.tag(name); }

    /** A tab list name with stats added; empty to leave the game's own. */
    public Optional<String> tabName(String name, String formatted) {
        var s = services.player(name);
        if (!s.resolved() && Card.ownTag(s).isEmpty()) return Optional.empty();
        return Optional.of(Card.tabName(settings.get(), s, playing(), formatted));
    }

    /** What is known about anyone in the tab list, in your lobby or not. Never looks anyone up. */
    public LobbyRow row(String name) { return snapshots.row(name); }

    /** What to write over a player's head; "" if nothing is known. Never looks anyone up. */
    public String overName(String name, boolean level, boolean ratio) {
        return Card.overName(settings.get(), services.player(name), playing(), level, ratio);
    }

    // ---- for the menu ----

    public Hypixel hypixel() { return services.hypixel(); }
    public Notes notes() { return services.notes(); }
    public Encounters encounters() { return services.encounters(); }
    public Backup backup() { return backup; }
    public void resetSession() { services.session().reset(); }

    /** The tag of a newer release than version, "" if none. Blocking: not for the client thread. */
    public static Optional<String> newerRelease(String repository, String version) {
        try (JdkHttp http = new JdkHttp(version)) {
            return Updates.fetch(http, repository, version);
        }
    }

    /** Saves what is left and stops. Blocks for a moment. */
    @Override
    public void close() {
        services.session().stopClock();
        try {
            owned.close();
        } catch (Exception e) {
            Thread.currentThread().interrupt();
        }
        services.notes().flush();
        services.encounters().flush();
        services.hypixel().close();
    }
}
