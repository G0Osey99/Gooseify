package dev.gooseify.client.ui;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Where our menu has each video setting and what it's called there, from assets/gooseify/video-settings.txt. That file explains itself. */
final class VideoLayout {
    /** One setting. What's empty here is as its mod has it. */
    record Line(String id, String name, String about, String words) {
    }

    /** {@code pairs} are plain switches, two beside each other. */
    record Group(String title, boolean pairs, List<Line> lines) {
    }

    /** {@code also} are the mods' own pages whose settings go here. */
    record Page(String id, List<String> also, String title, String note, List<Group> groups) {
    }

    private VideoLayout() {
    }

    static List<Page> load() {
        try (InputStream in = VideoLayout.class.getResourceAsStream("/assets/gooseify/video-settings.txt")) {
            return parse(new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static List<Page> parse(List<String> lines) {
        List<Page> pages = new ArrayList<>();
        for (String line : lines) {
            if (line.isBlank() || line.startsWith("#")) continue;
            if (line.startsWith("== ")) {
                String[] parts = parts(line.substring(3), 3);
                List<String> ids = List.of(parts[0].split(" "));
                pages.add(new Page(ids.getFirst(), ids, parts[1], parts[2], new ArrayList<>()));
            } else if (line.startsWith("-- ") || line.startsWith("++ ")) {
                pages.getLast().groups.add(new Group(line.substring(3).strip(), line.startsWith("+"), new ArrayList<>()));
            } else {
                String[] parts = parts(line, 4);
                pages.getLast().groups.getLast().lines.add(new Line(parts[0], parts[1], parts[2], parts[3]));
            }
        }
        return pages;
    }

    private static String[] parts(String line, int count) {
        String[] found = line.split("\\|", -1), parts = new String[count];
        if (found.length > count) throw new IllegalArgumentException("Too many parts: " + line);
        for (int i = 0; i < count; i++) parts[i] = i < found.length ? found[i].strip() : "";
        return parts;
    }
}
