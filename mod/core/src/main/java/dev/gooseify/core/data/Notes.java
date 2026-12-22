package dev.gooseify.core.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.gooseify.core.Clock;
import dev.gooseify.core.stats.PlayerStats;
import dev.gooseify.core.util.Json;
import dev.gooseify.core.util.Store;
import dev.gooseify.core.util.Text;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executor;

/**
 * notes.json. Changes are made in memory at once and written by the executor: the file is read, the unsaved changes
 * are replayed onto it (another game may have written too), and it's written back. A file that can't be read is never
 * written over.
 */
public final class Notes {
    private static final String FILE = "notes.json";
    private static final long TRY_AGAIN_MS = 5000;

    private enum What { PUT, REMOVE, LEARN, RESTORE }

    // name, uuid: whose note; note: what it becomes. RESTORE: PUT, unless there's a newer one.
    private record Change(What what, String name, String uuid, Note note) {}

    private final Clock clock;
    private final Store store;
    private final Executor executor;
    private final List<Note> notes = new ArrayList<>();
    private final List<Change> unsaved = new ArrayList<>();
    private boolean failed, queued;
    private long triedAt;

    public Notes(Clock clock, Store store, Executor executor) {
        this.clock = clock;
        this.store = store;
        this.executor = executor;
        executor.execute(this::load);
    }

    private void load() {
        var read = store.read(FILE);
        if (read.result() != Store.Result.OK) return;
        var saved = parse(read.text());
        if (saved.isEmpty()) {
            store.setAside(FILE); // typed by hand, so it's kept for the user to mend
            return;
        }
        synchronized (this) {
            rebase(saved.get());
        }
    }

    public synchronized Optional<Note> find(String name, String uuid, boolean nicked) {
        int at = match(name, uuid, nicked);
        if (at < 0) return Optional.empty();
        Note note = notes.get(at);
        // Now looked up, or renamed since: remember which account this is, or that it isn't one.
        boolean learned = !uuid.isEmpty() ? !note.uuid().equals(uuid) || !note.name().equalsIgnoreCase(name) : nicked && !note.nick();
        if (!learned) return Optional.of(note);
        Note now = note.knownAs(name, uuid, nicked);
        var change = new Change(What.LEARN, note.name(), note.uuid(), now);
        apply(change);
        unsaved.add(change); // written on the next tick: this can run while a frame is drawn
        return Optional.of(now);
    }

    /** A note with neither mark nor text is removed. */
    public void set(Note note) {
        if (note.name().isEmpty()) return;
        if (note.empty()) {
            remove(note);
            return;
        }
        Note dated = new Note(note.name(), note.uuid(), note.mark(), note.text(), clock.epochSeconds(), note.nick());
        change(new Change(What.PUT, note.name(), note.uuid(), dated));
    }

    public void remove(Note note) {
        synchronized (this) {
            if (match(note.name(), note.uuid(), note.nick()) < 0) return;
        }
        change(new Change(What.REMOVE, note.name(), note.uuid(), note));
    }

    private void change(Change change) {
        synchronized (this) {
            apply(change);
            unsaved.add(change);
        }
        save();
    }

    /** Newest first, with the name or text containing the filter. */
    public synchronized List<Note> all(String filter) {
        String f = Text.lower(filter);
        return notes.stream()
                .filter(n -> Text.lower(n.name()).contains(f) || Text.lower(n.text()).contains(f))
                .sorted(Comparator.comparingLong(Note::at).reversed())
                .toList();
    }

    public synchronized int count() { return notes.size(); }

    /** Some change couldn't be saved yet; it's tried again every few seconds. */
    public synchronized boolean unsaved() { return failed && !unsaved.isEmpty(); }

    /** Saves what is waiting. */
    public void tick() {
        synchronized (this) {
            if (unsaved.isEmpty() || queued || (failed && clock.millis() - triedAt <= TRY_AGAIN_MS)) return;
        }
        save();
    }

    private void save() {
        synchronized (this) {
            queued = true;
        }
        executor.execute(this::flush);
    }

    /** Writes on the calling thread. */
    public void flush() {
        synchronized (this) {
            queued = false;
            if (unsaved.isEmpty()) return;
            triedAt = clock.millis();
            failed = true;
        }
        store.locked(this::write);
    }

    private boolean write() {
        var read = store.read(FILE);
        if (read.result() == Store.Result.BUSY) return false;
        var saved = read.result() == Store.Result.OK ? parse(read.text()) : Optional.<List<Note>>empty();
        if (read.result() == Store.Result.OK && saved.isEmpty()) store.setAside(FILE);
        String text;
        int changes;
        synchronized (this) {
            saved.ifPresent(this::rebase);
            text = write(notes);
            changes = unsaved.size();
        }
        if (!store.write(FILE, text)) return false;
        synchronized (this) {
            unsaved.subList(0, changes).clear();
            failed = false;
        }
        return true;
    }

    private void rebase(List<Note> saved) {
        notes.clear();
        notes.addAll(saved);
        unsaved.forEach(this::apply);
    }

    // By account first; a note without one before another of that name, which may be someone else's.
    private int match(String name, String uuid, boolean nicked) {
        if (!uuid.isEmpty()) {
            for (int i = 0; i < notes.size(); ++i) if (notes.get(i).uuid().equals(uuid)) return i;
        } else {
            for (int i = 0; i < notes.size(); ++i) {
                Note n = notes.get(i);
                if (n.uuid().isEmpty() && n.nick() == nicked && n.name().equalsIgnoreCase(name)) return i;
            }
        }
        for (int i = 0; i < notes.size(); ++i) {
            Note n = notes.get(i);
            if (!n.name().equalsIgnoreCase(name)) continue;
            if (!uuid.isEmpty() ? n.uuid().isEmpty() && !n.nick() : !nicked || n.uuid().isEmpty()) return i;
        }
        return -1;
    }

    private void apply(Change c) {
        int at = match(c.name(), c.uuid(), c.note().nick());
        Note old = at < 0 ? null : notes.get(at);
        if (c.what() == What.LEARN) {
            if (old != null && old.uuid().equals(c.uuid())) notes.set(at, old.knownAs(c.note().name(), c.note().uuid(), c.note().nick()));
            return;
        }
        if (c.what() == What.RESTORE && old != null && old.at() >= c.note().at()) return;
        Note note = c.note();
        if (old != null) {
            if (note.uuid().isEmpty()) note = note.knownAs(note.name(), old.uuid(), note.nick() || old.nick());
            notes.remove(at);
        }
        if (c.what() != What.REMOVE) notes.add(note);
    }

    private static Optional<List<Note>> parse(String text) {
        JsonElement array = Json.parse(text);
        if (!array.isJsonArray()) return Optional.empty();
        return Optional.of(Json.items(array).stream().filter(JsonElement::isJsonObject)
                .map(j -> new Note(Json.str(j, "name"), Json.str(j, "uuid"), Note.Mark.from(Json.str(j, "mark")),
                        Json.str(j, "text"), Json.whole(j, "at"), Json.bool(j, "nick", false)))
                .filter(n -> !n.name().isEmpty() && !n.empty())
                .toList());
    }

    private static String write(List<Note> notes) {
        return Json.pretty(Json.array(notes.stream().map(n -> {
            JsonObject o = Json.object("name", n.name(), "uuid", n.uuid(), "mark", n.mark().id(), "text", n.text(), "at", n.at());
            if (n.nick()) o.add("nick", Json.element(true));
            return o;
        }).toList()));
    }

    /** As in notes.json. */
    public synchronized String export() { return write(notes); }

    /** The newer note of two stays. Returns how many were taken, or -1 if it isn't a list of notes. */
    public int importJson(String json) {
        var incoming = parse(json);
        if (incoming.isEmpty()) return -1;
        int taken = 0;
        synchronized (this) {
            for (Note n : incoming.get()) {
                int at = match(n.name(), n.uuid(), n.nick());
                if (at >= 0 && notes.get(at).at() >= n.at()) continue;
                var change = new Change(What.RESTORE, n.name(), n.uuid(), n);
                apply(change);
                unsaved.add(change);
                ++taken;
            }
        }
        if (taken > 0) save();
        return taken;
    }

    /** With your note as the first tag, if you have one on them. */
    public PlayerStats tagged(PlayerStats s) {
        String uuid = s.state() == PlayerStats.State.OK ? s.uuid() : "";
        return find(s.name(), uuid, s.state() == PlayerStats.State.NICKED)
                .map(n -> s.withFirstTag(n.asTag())).orElse(s);
    }
}
