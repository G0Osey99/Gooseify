package dev.gooseify.core.parse;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * A line that says who died: "Bob was killed by Alice.", "Bob's heart was broken by Alice. FINAL KILL!". killer: ""
 * when nobody did it. last: with their bed gone. killerAt: where that name is in the line, or -1; the dead one starts it.
 */
public record Kill(String dead, String killer, boolean last, int killerAt) {
    private static final List<String> NOT_DEATHS = List.of("disconnected", "reconnected", "purchased", "activated", "joined",
            "quit", "left", "has", "is");

    /** line: without colours. Empty for anything a player said, and for lines about somebody who isn't playing. */
    public static Optional<Kill> read(String line, Predicate<String> isPlayer) {
        if (!ChatLines.isServerLine(line)) return Optional.empty();
        int end = nameEnd(line, 0);
        String dead = line.substring(0, end);
        if (dead.isEmpty() || !isPlayer.test(dead)) return Optional.empty();
        boolean last = line.endsWith("FINAL KILL!");
        if (!last && !death(line, end)) return Optional.empty();
        // The kill messages from the shop put the name anywhere: "Bob was Alice's final #1,204." The last one is who did it.
        String killer = "";
        int killerAt = -1;
        for (int at = end; at < line.length(); ++at) {
            int to = nameEnd(line, at);
            if (to == at) continue;
            String word = line.substring(at, to);
            if (!word.equals(dead) && isPlayer.test(word)) {
                killer = word;
                killerAt = at;
            }
            at = to;
        }
        return Optional.of(new Kill(dead, killer, last, killerAt));
    }

    private static int nameEnd(String line, int from) {
        int end = from;
        while (end < line.length() && ChatLines.nameChar(line.charAt(end))) ++end;
        return end;
    }

    private static boolean death(String line, int end) {
        if (!line.endsWith(".") || line.contains("your party") || line.contains("the party")) return false;
        int from = line.indexOf(' ', end);
        if (from < 0) return false;
        String verb = line.substring(from + 1).split("[ .]", 2)[0];
        return !NOT_DEATHS.contains(verb);
    }
}
