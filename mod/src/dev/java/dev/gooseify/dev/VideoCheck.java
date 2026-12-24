package dev.gooseify.dev;

import dev.gooseify.client.ui.VideoSettings;
import dev.gooseify.client.ui.VideoSettings.Row;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Checks that our video settings change what Argentum and the mods around it really use. */
final class VideoCheck {
    /** These change the window or the screen it's on, which isn't nice to whoever is using the computer. */
    private static final List<String> LEAVE = List.of("fullscreen", "resolution", "dpi");

    private VideoCheck() {
    }

    static boolean run(Minecraft mc, VideoSettings settings, String command) {
        Path before = mc.gameDir.toPath().resolve("harness-video-before.txt"), after = mc.gameDir.toPath().resolve("harness-video-after.txt");
        try {
            switch (command) {
                // Also fails for a setting that a mod added and we have no words for.
                case "list" -> list(settings);
                // Gives every setting another value. "same" then finds them all, now or after a new start.
                case "change" -> {
                    Files.write(before, state(new VideoSettings()));
                    int changed = 0;
                    for (Row row : rows(settings)) {
                        if (!row.available() || LEAVE.stream().anyMatch(row.id::contains)) continue;
                        settings.set(row, row.at() + 1 < row.count() ? row.at() + 1 : row.at() - 1);
                        changed++;
                    }
                    Files.write(after, state(settings));
                    settings.finish();
                    Harness.say("VIDEO changed " + changed + " of " + rows(settings).size());
                    compare(after);
                }
                case "same" -> compare(after);
                // In a new install, nothing can say it was changed. Only before the first "change" in a folder.
                case "fresh" -> {
                    if (Files.exists(before)) return true;
                    for (Row row : rows(settings)) {
                        if (row.start() != row.at()) Harness.say("CHECK FAILED: " + row.id + " is " + row.at() + " in a new install, not " + row.start());
                    }
                }
                case "back" -> {
                    Map<String, Integer> was = read(before);
                    for (Row row : rows(settings)) settings.set(row, was.get(row.id));
                    settings.finish();
                    compare(before);
                }
                default -> {
                    return false;
                }
            }
        } catch (IOException | ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        return true;
    }

    private static void list(VideoSettings settings) {
        for (VideoSettings.Page page : settings.pages) {
            Harness.say("VIDEO PAGE " + page.id() + " \"" + page.title() + "\"" + (page.opens() == null ? "" : " opens a screen"));
            for (VideoSettings.Group group : page.groups()) {
                Harness.say("VIDEO   " + (group.pairs() ? "++ " : "-- ") + group.title());
                for (Row row : group.rows()) {
                    Harness.say("VIDEO   " + row.id + " \"" + row.name + "\" " + row.kind + " " + row.at() + "/" + row.count()
                            + (row.labels == null ? "" : " " + String.join(", ", row.labels)) + (row.available() ? "" : " unavailable") + (row.reloads() ? " reloads" : ""));
                }
            }
        }
        for (String id : settings.strangers) Harness.say("CHECK FAILED: " + id + " has no place in video-settings.txt");
    }

    /** Reads everything again, as a newly opened screen does, and compares. */
    private static void compare(Path file) throws IOException, ReflectiveOperationException {
        Map<String, Integer> wanted = read(file);
        int same = 0;
        for (Row row : rows(new VideoSettings())) {
            if (wanted.get(row.id) == row.at()) same++;
            else Harness.say("CHECK FAILED: " + row.id + " is " + row.at() + ", not " + wanted.get(row.id));
        }
        Harness.say("VIDEO " + same + " settings are as they were set");
    }

    private static List<Row> rows(VideoSettings settings) {
        List<Row> rows = new ArrayList<>();
        for (VideoSettings.Page page : settings.pages) for (VideoSettings.Group group : page.groups()) rows.addAll(group.rows());
        return rows;
    }

    private static List<String> state(VideoSettings settings) {
        return rows(settings).stream().map(row -> row.id + "=" + row.at()).toList();
    }

    private static Map<String, Integer> read(Path file) throws IOException {
        Map<String, Integer> state = new LinkedHashMap<>();
        for (String line : Files.readAllLines(file)) state.put(line.substring(0, line.lastIndexOf('=')), Integer.valueOf(line.substring(line.lastIndexOf('=') + 1)));
        return state;
    }
}
