package dev.gooseify.core.data;

import dev.gooseify.core.stats.Tag;

/**
 * Your own note on a player. uuid: undashed, "" until they've been looked up; notes follow name changes by it. at:
 * unix seconds of the last change. nick: about a nick, so it never belongs to an account.
 */
public record Note(String name, String uuid, Mark mark, String text, long at, boolean nick) {
    public enum Mark {
        NONE, AVOID, GOOD;

        String id() {
            return this == AVOID ? "avoid" : this == GOOD ? "good" : "";
        }

        static Mark from(String id) {
            return id.equals("avoid") ? AVOID : id.equals("good") ? GOOD : NONE;
        }
    }

    /** The tag source of your own notes. */
    public static final String SOURCE = "You";

    public static Note of(String name, Mark mark, String text) {
        return new Note(name, "", mark, text, 0, false);
    }

    boolean empty() {
        return mark == Mark.NONE && text.isEmpty();
    }

    Note knownAs(String newName, String account, boolean nicked) {
        return new Note(newName, account, mark, text, at, nicked);
    }

    public Tag asTag() {
        String shortText = mark == Mark.AVOID ? "Avoid" : mark == Mark.GOOD ? "Good" : "Note";
        String label = mark == Mark.AVOID ? "Avoid" : mark == Mark.GOOD ? "Good teammate" : "Your note";
        int color = mark == Mark.AVOID ? 0xFF5555 : mark == Mark.GOOD ? 0x55FF55 : 0x55FFFF;
        return new Tag(SOURCE, shortText, label, text, color, true, mark != Mark.AVOID, "", "");
    }
}
