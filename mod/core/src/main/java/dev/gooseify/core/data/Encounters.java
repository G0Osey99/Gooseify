package dev.gooseify.core.data;

import dev.gooseify.core.Clock;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.Hypixel;
import dev.gooseify.core.util.Store;
import dev.gooseify.core.util.Text;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * encounters.json: who you've played with, once per game. Changes are made in memory and replayed onto the file when
 * it's written, a moment later, so another game's records aren't lost.
 */
public final class Encounters {
    private static final String FILE = "encounters.json";
    private static final long SAVE_AFTER_MS = 2000; // a lobby fills in over a second or two: save it once

    private sealed interface Change {}
    private record Seen(String name, String uuid, String server, GameMode mode, long at) implements Change {}
    private record Restored(List<Encounter> entries) implements Change {}
    private record Cleared() implements Change {}

    private final Clock clock;
    private final Store store;
    private final Executor executor;
    private EncounterBook book = new EncounterBook();
    private final List<Change> unsaved = new ArrayList<>();
    private long changedAt;
    private boolean queued;

    public Encounters(Clock clock, Store store, Executor executor) {
        this.clock = clock;
        this.store = store;
        this.executor = executor;
        executor.execute(this::load);
    }

    /** One name for a server: chat says "mini12A" and "mega3B" where the sidebar says "m12A" and "M3B". */
    public static String serverId(String server) {
        if (server.startsWith("mini")) return "m" + server.substring(4);
        return server.startsWith("mega") ? "M" + server.substring(4) : server;
    }

    private void load() {
        var read = store.read(FILE);
        if (read.result() != Store.Result.OK) return; // busy: the first save adds to it
        var saved = EncounterBook.parse(read.text(), Encounters::serverId);
        if (saved.isEmpty()) {
            store.setAside(FILE);
            return;
        }
        synchronized (this) {
            book = saved.get();
            unsaved.forEach(c -> apply(book, c));
            book.prune(clock.epochSeconds());
        }
    }

    private static void apply(EncounterBook to, Change change) {
        switch (change) {
            case Seen s -> to.seen(s.name(), s.uuid(), s.server(), s.mode(), s.at());
            case Restored r -> r.entries().forEach(to::restore);
            case Cleared c -> to.clear();
        }
    }

    /** The players of a game (not of a hub: server must be a game's). */
    public synchronized void record(List<Hypixel.Seen> players, String server, String self, GameMode mode) {
        if (server.isEmpty()) return;
        String id = serverId(server);
        for (var p : players) {
            if (p.name().isEmpty() || p.name().equalsIgnoreCase(self)) continue;
            var seen = new Seen(p.name(), p.uuid(), id, mode, clock.epochSeconds());
            if (book.seen(seen.name(), seen.uuid(), id, mode, seen.at())) changed(seen);
        }
    }

    private void changed(Change change) {
        if (unsaved.isEmpty()) changedAt = clock.millis();
        unsaved.add(change);
    }

    /** Games before the current one. */
    public synchronized int timesBefore(String name, String uuid, String currentServer) {
        return book.find(name, uuid)
                .map(e -> e.games() - (EncounterBook.sameGame(e, serverId(currentServer), clock.epochSeconds()) ? 1 : 0))
                .orElse(0);
    }

    /** Last seen first. */
    public synchronized List<Encounter> recent(String filter, int max) {
        String f = Text.lower(filter);
        return book.all().stream()
                .filter(e -> Text.lower(e.name()).contains(f))
                .sorted(Comparator.comparingLong(Encounter::last).reversed())
                .limit(max)
                .toList();
    }

    public synchronized int count() { return book.size(); }

    public synchronized void clear() {
        book.clear();
        changed(new Cleared());
    }

    /** As in encounters.json. */
    public synchronized String export() { return book.write(); }

    /** Returns how many players were added or updated, or -1 if it isn't a history. */
    public int importJson(String json) {
        var incoming = EncounterBook.parse(json, Encounters::serverId);
        if (incoming.isEmpty()) return -1;
        synchronized (this) {
            var taken = incoming.get().all().stream().filter(book::restore).toList();
            if (!taken.isEmpty()) changed(new Restored(taken));
            return taken.size();
        }
    }

    public void tick() {
        synchronized (this) {
            if (queued || unsaved.isEmpty() || clock.millis() - changedAt < SAVE_AFTER_MS) return;
            queued = true;
        }
        executor.execute(this::flush);
    }

    /** Writes on the calling thread. */
    public void flush() {
        synchronized (this) {
            queued = false;
            if (unsaved.isEmpty()) return;
        }
        store.locked(this::write);
    }

    private boolean write() {
        var read = store.read(FILE);
        EncounterBook mine;
        List<Change> changes;
        synchronized (this) {
            mine = book.copy();
            changes = List.copyOf(unsaved);
            unsaved.clear();
        }
        var saved = read.result() == Store.Result.OK ? EncounterBook.parse(read.text(), Encounters::serverId)
                : java.util.Optional.<EncounterBook>empty();
        boolean cleared = changes.stream().anyMatch(c -> c instanceof Cleared);
        if (read.result() == Store.Result.OK && saved.isEmpty() && !cleared) store.setAside(FILE);
        // What's in the file, plus what happened here; or all of memory if there's nothing to add to.
        saved.ifPresent(b -> changes.forEach(c -> apply(b, c)));
        EncounterBook next = saved.orElse(mine);
        next.prune(clock.epochSeconds());
        boolean written = read.result() != Store.Result.BUSY && store.write(FILE, next.write());
        synchronized (this) {
            settle(next, changes, written);
        }
        return written;
    }

    private void settle(EncounterBook saved, List<Change> changes, boolean written) {
        if (!written) {
            unsaved.addAll(0, changes);
            changedAt = clock.millis();
            return;
        }
        unsaved.forEach(c -> apply(saved, c)); // what has happened since
        book = saved;
    }
}
