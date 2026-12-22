package dev.gooseify.core.stats;

import dev.gooseify.core.util.Text;
import java.util.Collections;
import java.util.List;

/**
 * Figures per duel type, each with all of its sizes together (Bridge is 1v1, doubles, 3v3...), which is how Hypixel
 * gives titles. Type 0 is every duel together.
 */
public record Duels(List<GameRecord> types) {
    /**
     * halves: wins needed for a title, in halves of the usual amount (2 is usual, 1 the longer duels, 4 overall).
     * keys: Hypixel's modes. streak: the type's own winstreak fields. words: how text names it.
     */
    record Type(String id, String name, int halves, List<String> keys, String streak, List<String> words) {}

    /** A duel title; text "" below the first. color: section-sign colour code. */
    public record Title(String text, char color) {}

    private static Type type(String id, String name, int halves, String keys, String streak, String words) {
        return new Type(id, name, halves, keys.isEmpty() ? List.of() : List.of(keys.split(" ")), streak, List.of(words.split(",")));
    }

    static final List<Type> TYPES = List.of(
            type("overall", "Overall", 4, "", null, ""),
            type("bridge", "Bridge", 1,
                    "bridge_duel bridge_doubles bridge_threes bridge_four bridge_2v2v2v2 bridge_3v3v3v3 capture_threes",
                    "bridge", "bridge,capture"),
            type("skywars", "SkyWars", 2, "sw_duel sw_doubles sw_four", "skywars", "skywars,sky wars,sw"),
            type("bedwars", "Bed Wars", 2, "bedwars_two_one_duels bedwars_two_one_duels_rush", "bedwars", "bedwars,bed wars,bed rush"),
            type("megawalls", "Mega Walls", 1, "mw_duel mw_doubles mw_four", "mega_walls", "megawalls,mega walls,mw"),
            type("spleef", "Spleef", 2, "spleef_duel bowspleef_duel", "tnt_games", "spleef,bowspleef"),
            type("nodebuff", "NoDebuff", 1, "potion_duel", "no_debuff", "nodebuff,no debuff,potion"),
            type("uhc", "UHC", 2, "uhc_duel uhc_doubles uhc_four uhc_meetup", "uhc", "uhc"),
            type("classic", "Classic", 2, "classic_duel classic_doubles", "classic", "classic"),
            type("op", "OP", 2, "op_duel op_doubles", "op", "op"),
            type("sumo", "Sumo", 2, "sumo_duel", "sumo", "sumo"),
            type("blitz", "Blitz", 2, "blitz_duel", null, "blitz"),
            type("combo", "Combo", 2, "combo_duel", "combo", "combo"),
            type("boxing", "Boxing", 1, "boxing_duel", null, "boxing"),
            type("parkour", "Parkour", 1, "parkour_eight", null, "parkour"),
            type("quake", "Quakecraft", 2, "quake_duel", null, "quake,quakecraft"),
            type("arena", "Arena", 2, "duel_arena", null, "arena"),
            type("bow", "Bow", 2, "bow_duel", "bow", "bow"));

    public static final int COUNT = TYPES.size();
    public static final Duels NONE = new Duels(Collections.nCopies(COUNT, GameRecord.NONE));

    public Duels {
        types = List.copyOf(types);
    }

    public GameRecord of(int type) { return types.get(valid(type)); }

    private static int valid(int type) { return type > 0 && type < COUNT ? type : 0; }
    public static String id(int type) { return TYPES.get(valid(type)).id(); }
    public static String name(int type) { return TYPES.get(valid(type)).name(); }

    /** The duel type a sidebar line or /locraw mode names ("Bridge Doubles", "DUELS_SW_DUEL"); 0 if none. */
    public static int typeFrom(String text) {
        String words = " " + Text.lower(text).replaceAll("[^a-z0-9]+", " ").strip() + " ";
        for (int i = 1; i < COUNT; ++i) {
            for (String w : TYPES.get(i).words()) if (words.contains(" " + w + " ")) return i;
        }
        return 0;
    }

    private record Tier(String name, int wins, int step, int most, char color) {}

    // First at `wins`, the next number every `step`, up to `most`.
    private static final List<Tier> TIERS = List.of(
            new Tier("Rookie", 50, 10, 5, '7'), new Tier("Iron", 100, 30, 5, 'f'), new Tier("Gold", 250, 50, 5, '6'),
            new Tier("Diamond", 500, 100, 5, '3'), new Tier("Master", 1000, 200, 5, '2'), new Tier("Legend", 2000, 600, 5, '4'),
            new Tier("Grandmaster", 5000, 1000, 5, 'e'), new Tier("Godlike", 10000, 3000, 5, '5'),
            new Tier("Celestial", 25000, 5000, 5, 'b'), new Tier("Divine", 50000, 10000, 5, 'd'),
            new Tier("Ascended", 100000, 10000, 50, 'c'));

    public static Title title(int type, int wins) {
        long halves = TYPES.get(valid(type)).halves(), have = 2L * wins;
        Tier tier = null;
        for (Tier t : TIERS) if (have >= t.wins() * halves) tier = t;
        if (tier == null) return new Title("", '7');
        int number = (int) Math.min(tier.most(), (have - tier.wins() * halves) / (tier.step() * halves) + 1);
        return new Title(tier.name() + (number > 1 ? " " + roman(number) : ""), tier.color());
    }

    // Titles go up to L (50).
    private static String roman(int n) {
        int[] values = {50, 40, 10, 9, 5, 4, 1};
        String[] marks = {"L", "XL", "X", "IX", "V", "IV", "I"};
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < values.length; ++i) {
            for (; n >= values[i]; n -= values[i]) out.append(marks[i]);
        }
        return out.toString();
    }
}
