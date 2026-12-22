package dev.gooseify.core.parse;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** A Bed Wars game followed from chat: who is out or respawning, and your own counts. */
public final class LiveGame {
    public static final long RESPAWN_MS = 5000;
    private static final String BED = "BED DESTRUCTION > ";
    private static final List<String> NOT_DEATHS = List.of("disconnected", "reconnected", "purchased", "activated", "joined",
            "quit", "left", "has", "is");

    public record Tally(int kills, int finals, int beds) {
        public static final Tally NONE = new Tally(0, 0, 0);
    }

    private final Set<String> out = new HashSet<>();
    private final Map<String, Long> back = new HashMap<>(); // name -> when they respawn
    private int kills, finals, beds;

    public void clear() {
        out.clear();
        back.clear();
        kills = finals = beds = 0;
    }

    public Tally yours() { return new Tally(kills, finals, beds); }

    /** Died with their bed gone. */
    public boolean out(String name) { return out.contains(name); }

    /** Seconds, rounded up; 0: not waiting. */
    public int respawnIn(String name, long now) {
        Long at = back.get(name);
        return at == null || now >= at ? 0 : (int) ((at - now + 999) / 1000);
    }

    /** line: a server line without colours. */
    public void onLine(String line, Predicate<String> isPlayer, String self, long now) {
        if (line.startsWith(BED)) {
            if (!line.startsWith("Your Bed", BED.length()) && ChatLines.hasName(line, self, BED.length())) ++beds;
            return;
        }
        // Deaths start with who died: "Bob was killed by Alice.", "Bob's heart was broken by Alice."
        int end = 0;
        while (end < line.length() && ChatLines.nameChar(line.charAt(end))) ++end;
        String dead = line.substring(0, end);
        if (dead.isEmpty() || !isPlayer.test(dead)) return;
        boolean last = line.endsWith("FINAL KILL!");
        if (!last && !death(line, end)) return;
        boolean yours = !dead.equals(self) && ChatLines.hasName(line, self, end);
        if (last) {
            out.add(dead);
            back.remove(dead);
            if (yours) ++finals;
        } else {
            back.put(dead, now + RESPAWN_MS);
            if (yours) ++kills;
        }
    }

    private static boolean death(String line, int end) {
        if (!line.endsWith(".") || line.contains("your party") || line.contains("the party")) return false;
        int from = line.indexOf(' ', end);
        if (from < 0) return false;
        String verb = line.substring(from + 1).split("[ .]", 2)[0];
        return !NOT_DEATHS.contains(verb);
    }
}
