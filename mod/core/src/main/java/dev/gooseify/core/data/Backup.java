package dev.gooseify.core.data;

import com.google.gson.JsonElement;
import dev.gooseify.core.Clock;
import dev.gooseify.core.util.Json;
import dev.gooseify.core.util.Store;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;

/** Your notes and encounters as one file in "backups". All of it reads or writes: not for the render thread. */
public final class Backup {
    private static final int MOST_SHOWN = 10;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss");

    private final Clock clock;
    private final Notes notes;
    private final Encounters encounters;
    private final Store folder;

    public Backup(Clock clock, Store store, Notes notes, Encounters encounters) {
        this.clock = clock;
        this.notes = notes;
        this.encounters = encounters;
        this.folder = new Store(store.file("backups"));
    }

    public Path folder() { return folder.folder(); }

    /** The new file's name, or "" if it couldn't be written. */
    public String export() {
        var now = Instant.ofEpochMilli(clock.epochMillis()).atZone(ZoneId.systemDefault());
        String name = "Gooseify-backup-" + STAMP.format(now) + ".json";
        var all = Json.object("gooseifyBackup", 1, "savedAt", clock.epochSeconds(), "notes", Json.parse(notes.export()),
                "encounters", Json.parse(encounters.export()));
        return folder.write(name, Json.pretty(all)) ? name : "";
    }

    /** Backup files, newest first, at most 10. */
    public List<String> list() {
        try (var files = Files.list(folder.folder())) {
            return files.filter(f -> f.getFileName().toString().endsWith(".json"))
                    .sorted(Comparator.comparing(Backup::modified).thenComparing(Path::getFileName).reversed())
                    .limit(MOST_SHOWN)
                    .map(f -> f.getFileName().toString())
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static FileTime modified(Path file) {
        try {
            return Files.getLastModifiedTime(file);
        } catch (IOException e) {
            return FileTime.fromMillis(0);
        }
    }

    /** Merges a backup in, and says what happened. */
    public String restore(String file) {
        // A name from the list, never a path out of the folder.
        var read = file.contains("/") || file.contains("\\") ? null : folder.read(file);
        if (read == null || read.result() != Store.Result.OK) return "Couldn't read " + file;
        JsonElement all = Json.parse(read.text());
        if (!Json.has(all, "gooseifyBackup") || !Json.has(all, "notes") || !Json.has(all, "encounters")) {
            return file + " isn't a Gooseify backup";
        }
        int noted = notes.importJson(Json.write(Json.get(all, "notes")));
        int met = encounters.importJson(Json.write(Json.get(all, "encounters")));
        if (noted < 0 || met < 0) return file + " is damaged. What could be read was added";
        if (noted == 0 && met == 0) return "Nothing new in it";
        return "Added or updated " + noted + (noted == 1 ? " note and " : " notes and ") + met + (met == 1 ? " player" : " players");
    }
}
