package dev.gooseify.client.util;

import java.util.HashMap;
import java.util.Map;

/** Puts other words in place of players' names, wherever the game or the client writes them. */
public final class Names {
    /** Names that are also words the game writes, such as a team's. Those are left alone. */
    private static final java.util.Set<String> WORDS = java.util.Set.of("red", "blue", "green", "yellow", "aqua", "white", "pink", "gray",
            "team", "you", "your", "kills", "finals", "beds", "mode", "map", "players", "next", "party", "guild", "friend", "player");
    private static final int REMEMBERED = 2048;

    private static Map<String, String> instead = Map.of();
    private static final Map<String, String> SHOWN = new HashMap<>();

    private Names() {
    }

    /** What to write for each name. Empty for no changes. */
    public static void replace(Map<String, String> names) {
        if (names.equals(instead)) return;
        instead = Map.copyOf(names);
        SHOWN.clear();
    }

    /** Whether a name can be told from an ordinary word. */
    public static boolean canReplace(String name) {
        if (name.length() < 3 || WORDS.contains(name.toLowerCase(java.util.Locale.ROOT))) return false;
        return name.chars().allMatch(Names::partOfName);
    }

    /** The text with every name in it replaced. Asked for many times a frame, so the answer is remembered. */
    public static String shown(String text) {
        if (instead.isEmpty() || text == null || text.length() < 3) return text;
        String known = SHOWN.get(text);
        if (known != null) return known;
        if (SHOWN.size() >= REMEMBERED) SHOWN.clear();
        String shown = rewrite(text);
        SHOWN.put(text, shown);
        return shown;
    }

    private static String rewrite(String text) {
        StringBuilder out = null;
        int copied = 0;
        for (int i = 0; i < text.length(); ) {
            if (text.charAt(i) == '\u00a7') {
                i += 2;  // a colour code's letter isn't part of the name after it
                continue;
            }
            if (!partOfName(text.charAt(i))) {
                i++;
                continue;
            }
            int end = i + 1;
            while (end < text.length() && partOfName(text.charAt(end))) end++;
            String other = instead.get(text.substring(i, end));
            if (other != null) {
                if (out == null) out = new StringBuilder(text.length() + 8);
                out.append(text, copied, i).append(other);
                copied = end;
            }
            i = end;
        }
        return out == null ? text : out.append(text, copied, text.length()).toString();
    }

    private static boolean partOfName(int c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_';
    }
}
