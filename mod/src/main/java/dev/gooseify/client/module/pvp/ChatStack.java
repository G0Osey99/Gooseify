package dev.gooseify.client.module.pvp;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Notices when a chat line is one that was just there. Every line gets a number; a repeat gets the number of the line
 * it repeats, and Minecraft then takes the old one out by itself.
 */
final class ChatStack {
    /** Minecraft and other mods number lines from 0 up or from small negatives, so these start far below. */
    static final int FIRST = -0x40000000;
    /** Milliseconds. A line that's older than this starts again at one. */
    static final long RECENT = 60_000;
    private static final int REMEMBERED = 100;

    record Line(int id, int count) {
    }

    private static final class Seen {
        int id, count;
        long last;
    }

    private final Map<String, Seen> lines = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Seen> eldest) {
            return size() > REMEMBERED;
        }
    };
    private int next = FIRST;

    Line add(String text, long now) {
        Seen seen = lines.get(text);
        if (seen == null || now - seen.last > RECENT) {
            seen = new Seen();
            seen.id = nextId();
            lines.put(text, seen);
        }
        seen.count++;
        seen.last = now;
        return new Line(seen.id, seen.count);
    }

    /** For a line that never stacks. */
    int nextId() {
        return next--;
    }

    void clear() {
        lines.clear();
    }

    static boolean owns(int id) {
        return id <= FIRST;
    }

    /** Blank lines and rows of dashes are there for their looks, often in pairs. */
    static boolean stackable(String plain) {
        return plain.codePoints().anyMatch(Character::isLetterOrDigit);
    }
}
