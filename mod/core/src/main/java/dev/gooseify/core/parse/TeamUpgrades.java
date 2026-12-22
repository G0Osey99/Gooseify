package dev.gooseify.core.parse;

import dev.gooseify.core.util.Text;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What your team has bought in this Bed Wars game, from the lines chat shows your team. */
public final class TeamUpgrades {
    /** In the order they're shown. */
    public enum Kind { SHARPNESS, PROTECTION, HASTE, FORGE, HEAL_POOL, BOOTS, DRAGON }

    /** tier: from 1. traps: the next to go off first. */
    public record View(Map<Kind, Integer> tiers, List<String> traps) {
        public static final View NONE = new View(Map.of(), List.of());

        public boolean isEmpty() { return tiers.isEmpty() && traps.isEmpty(); }
    }

    private static final int MOST_TRAPS = 3;
    private static final Pattern BOUGHT = Pattern.compile("(?:\\[[^\\]]+\\] )*\\w{1,16} purchased (.+?)!?");
    private static final Pattern REMOVED = Pattern.compile("Removed (.+) from the queue!?");
    private static final Map<String, Kind> NAMES = Map.of("sharpened swords", Kind.SHARPNESS, "reinforced armor", Kind.PROTECTION,
            "maniac miner", Kind.HASTE, "heal pool", Kind.HEAL_POOL, "cushioned boots", Kind.BOOTS, "dragon buff", Kind.DRAGON);
    private static final List<String> FORGES = List.of("iron forge", "golden forge", "emerald forge", "molten forge");
    private static final List<String> NUMERALS = List.of("i", "ii", "iii", "iv");

    private final Map<Kind, Integer> tiers = new EnumMap<>(Kind.class);
    private final List<String> traps = new ArrayList<>();
    private View view = View.NONE;

    public void clear() {
        tiers.clear();
        traps.clear();
        view = View.NONE;
    }

    public View view() { return view; }

    /** Goes on from what was known before, for a game you come back to. */
    public void restore(View before) {
        clear();
        tiers.putAll(before.tiers());
        traps.addAll(before.traps());
        changed();
    }

    /** line: a server line without colours. */
    public void onLine(String line) {
        Matcher gone = REMOVED.matcher(line.strip());
        if (gone.matches() && traps.remove(trap(Text.lower(gone.group(1))))) changed();
        Matcher m = BOUGHT.matcher(line.strip());
        if (!m.matches()) return;
        String what = Text.lower(m.group(1));
        int forge = FORGES.indexOf(what);
        if (forge >= 0) {
            own(Kind.FORGE, forge + 1);
            return;
        }
        int space = what.lastIndexOf(' ');
        int numeral = space < 0 ? -1 : NUMERALS.indexOf(what.substring(space + 1));
        Kind kind = NAMES.get(numeral < 0 ? what : what.substring(0, space));
        if (kind != null) {
            own(kind, Math.max(numeral, 0) + 1);
            return;
        }
        String trap = trap(what);
        if (trap.isEmpty() || traps.size() >= MOST_TRAPS) return;
        traps.add(trap);
        changed();
    }

    /** lower: what the announcement said, in lower case. The first in the queue, if it doesn't say which. */
    public void trapWentOff(String lower) {
        if (traps.isEmpty()) return;
        if (!traps.remove(trap(lower))) traps.removeFirst();
        changed();
    }

    private void own(Kind kind, int tier) {
        if (tiers.merge(kind, tier, Math::max) != null) changed();
    }

    private void changed() {
        view = new View(java.util.Collections.unmodifiableMap(new EnumMap<>(tiers)), List.copyOf(traps));
    }

    // "Alarm", "Miner Fatigue", "It's a Trap!".
    private static String trap(String lower) {
        return ChatLines.trapName(lower).replaceFirst(" \\(.*", "").replaceFirst(" Trap$", "");
    }
}
