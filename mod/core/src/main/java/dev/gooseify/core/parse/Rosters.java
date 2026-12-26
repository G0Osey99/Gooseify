package dev.gooseify.core.parse;

import dev.gooseify.core.stats.Hypixel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Who belongs to the game, from successive readings of the tab list. */
public final class Rosters {
    private Rosters() {}

    /**
     * Shop NPCs: a game lists them for its first seconds under random names. They have no team, so once teams are given
     * out, anyone who hasn't had one is left out.
     */
    public static final class Teams {
        private final Set<String> players = new HashSet<>();

        public void clear() { players.clear(); }
        public boolean known() { return !players.isEmpty(); }

        public void see(String name, char letter) {
            if (letter != 0) players.add(name);
        }

        public boolean isPlayer(String name, char letter, String self) {
            return letter != 0 || players.isEmpty() || name.equals(self) || players.contains(name);
        }
    }

    /** Everyone who has been in the game: the dead leave the tab list but not the game. */
    public static final class Game {
        private static final int SURE = 5; // reads: a name gone before that was a placeholder from the start

        private static final class Seen {
            String uuid = "";
            boolean account;
            int times;
            boolean here;
        }

        private final Map<String, Seen> players = new TreeMap<>();

        public void clear() { players.clear(); }

        public List<Hypixel.Seen> see(List<Hypixel.Seen> now) {
            players.values().forEach(s -> s.here = false);
            for (var p : now) {
                Seen s = players.computeIfAbsent(p.name(), k -> new Seen());
                s.here = true;
                ++s.times;
                // Nobody turns into a nick in the middle of a game, even if a server lists them under a made-up UUID.
                if (p.uuid().isEmpty() || s.account && !p.account()) continue;
                s.uuid = p.uuid();
                s.account = p.account();
            }
            players.values().removeIf(s -> !s.here && s.times < SURE);
            List<Hypixel.Seen> all = new ArrayList<>();
            players.forEach((name, s) -> all.add(new Hypixel.Seen(name, s.uuid)));
            return all;
        }

        /** In the game, but not in the last list. */
        public boolean away(String name) {
            Seen s = players.get(name);
            return s != null && !s.here;
        }
    }
}
