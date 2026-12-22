package dev.gooseify.core.stats;

import com.google.gson.JsonElement;
import dev.gooseify.core.util.Json;
import dev.gooseify.core.util.Text;
import java.util.ArrayList;
import java.util.List;

/** Figures from a player's "stats" object. Missing or odd values count as 0. */
final class HypixelReply {
    private HypixelReply() {}

    private static int count(JsonElement o, String key, int missing) {
        return (int) Math.clamp(Json.num(o, key, missing), Math.min(missing, 0), 2e9);
    }

    private static int count(JsonElement o, String key) { return count(o, key, 0); }

    static BedwarsRecord bedwars(JsonElement stats, String prefix) {
        JsonElement bw = Json.get(stats, "Bedwars");
        return new BedwarsRecord(
                count(bw, prefix + "final_kills_bedwars"), count(bw, prefix + "final_deaths_bedwars"),
                count(bw, prefix + "wins_bedwars"), count(bw, prefix + "losses_bedwars"),
                count(bw, prefix + "beds_broken_bedwars"), count(bw, prefix + "beds_lost_bedwars"),
                count(bw, prefix + "winstreak", -1));
    }

    static List<BedwarsRecord> bedwarsModes(JsonElement stats) {
        List<BedwarsRecord> out = new ArrayList<>(Bedwars.NO_MODES);
        for (int i = 1; i < Bedwars.MODES; ++i) out.set(i, bedwars(stats, Bedwars.KEYS[i] + "_"));
        return List.copyOf(out);
    }

    static double stars(JsonElement stats) {
        return Bedwars.star(Json.whole(Json.get(stats, "Bedwars"), "Experience"));
    }

    static SkyWars skywars(JsonElement stats) {
        JsonElement sw = Json.get(stats, "SkyWars");
        double stars = SkyWars.level((long) Json.num(sw, "skywars_experience", 0));
        String shown = "";
        // Hypixel's own number, when it's there, beats counting.
        String text = Json.str(sw, "levelFormatted");
        String digits = firstNumber(text);
        if (!digits.isEmpty() && digits.length() < 7) {
            if (Integer.parseInt(digits) != (int) stars) stars = Integer.parseInt(digits);
            String bracketed = Json.str(sw, "levelFormattedWithBrackets");
            shown = (bracketed.isEmpty() ? text : bracketed).stripTrailing();
        }
        var all = new GameRecord(count(sw, "wins"), count(sw, "losses"), count(sw, "kills"), count(sw, "deaths"), -1, -1);
        return new SkyWars(stars, all, shown);
    }

    private static String firstNumber(String text) {
        StringBuilder digits = new StringBuilder();
        for (char c : Text.stripColors(text).toCharArray()) {
            if (c >= '0' && c <= '9') digits.append(c);
            else if (!digits.isEmpty()) break;
        }
        return digits.toString();
    }

    static Duels duels(JsonElement stats) {
        JsonElement d = Json.get(stats, "Duels");
        List<GameRecord> out = new ArrayList<>();
        for (int i = 0; i < Duels.COUNT; ++i) out.add(noWinsNoSecrets(i == 0 ? overall(d) : duelType(d, Duels.TYPES.get(i))));
        return new Duels(out);
    }

    // No wins, so there's nothing hidden.
    private static GameRecord noWinsNoSecrets(GameRecord r) {
        return r.wins() > 0 ? r : new GameRecord(r.wins(), r.losses(), r.kills(), r.deaths(), 0, 0);
    }

    private static GameRecord overall(JsonElement d) {
        return new GameRecord(count(d, "wins"), count(d, "losses"), count(d, "kills"), count(d, "deaths"),
                count(d, "current_winstreak", -1), count(d, "best_overall_winstreak", -1));
    }

    private static GameRecord duelType(JsonElement d, Duels.Type type) {
        int wins = 0, losses = 0, kills = 0, deaths = 0, streak = -1, best = -1;
        for (String k : type.keys()) {
            wins += count(d, k + "_wins");
            losses += count(d, k + "_losses");
            // The Bridge counts its kills under names of its own.
            kills += count(d, k + "_bridge_kills", count(d, k + "_kills"));
            deaths += count(d, k + "_bridge_deaths", count(d, k + "_deaths"));
            best = Math.max(best, count(d, "best_winstreak_mode_" + k, -1));
            // Only right for the whole type when it has a single mode.
            if (type.keys().size() == 1) streak = count(d, "current_winstreak_mode_" + k, -1);
        }
        if (type.id().equals("bedwars")) { // these have totals too
            wins = Math.max(wins, count(d, "wins_bedwars"));
            losses = Math.max(losses, count(d, "losses_bedwars"));
            kills = Math.max(kills, count(d, "kills_bedwars"));
            deaths = Math.max(deaths, count(d, "deaths_bedwars"));
        }
        if (type.streak() != null) {
            best = Math.max(best, count(d, "best_" + type.streak() + "_winstreak", -1));
            streak = count(d, "current_" + type.streak() + "_winstreak", streak);
        }
        return new GameRecord(wins, losses, kills, deaths, streak, best);
    }
}
