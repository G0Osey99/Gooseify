package dev.gooseify.core.stats;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.gooseify.core.data.LiveCounts.Counts;
import dev.gooseify.core.util.Json;

/** A session's starting figures, in the session file and against the latest ones. */
public final class Baselines {
    private Baselines() {}

    public static JsonObject write(PlayerStats s) {
        var o = s.overall();
        return Json.object("finals", o.finals(), "finalDeaths", o.finalDeaths(), "wins", o.wins(), "losses", o.losses(),
                "beds", o.beds(), "bedsLost", o.bedsLost(), "stars", s.stars(), "skywarsStars", s.sky().stars(),
                "skywars", StatsJson.record(s.sky().all()), "duels", StatsJson.duels(s.duels()));
    }

    /** What an older file lacks comes from now. */
    public static PlayerStats read(JsonElement j, PlayerStats now) {
        var record = new BedwarsRecord(Json.integer(j, "finals", 0), Json.integer(j, "finalDeaths", 0),
                Json.integer(j, "wins", 0), Json.integer(j, "losses", 0), Json.integer(j, "beds", 0),
                Json.integer(j, "bedsLost", 0), -1);
        SkyWars sky = Json.has(j, "skywars")
                ? new SkyWars(Json.num(j, "skywarsStars", 0), StatsJson.record(Json.get(j, "skywars")), "") : now.sky();
        Duels duels = Json.has(j, "duels") ? StatsJson.duels(Json.get(j, "duels")) : now.duels();
        return of(now.name(), record, Json.num(j, "stars", 0), sky, duels);
    }

    /** base with its Bed Wars counts no higher than shown: a miscounted game must not count against you. */
    public static PlayerStats clamp(PlayerStats base, Counts shown) {
        var o = base.overall();
        var record = new BedwarsRecord(Math.min(o.finals(), shown.finals()), Math.min(o.finalDeaths(), shown.finalDeaths()),
                o.wins(), o.losses(), Math.min(o.beds(), shown.beds()), Math.min(o.bedsLost(), shown.bedsLost()), -1);
        return of(base.name(), record, base.stars(), base.sky(), base.duels());
    }

    /** now with the given Bed Wars counts. */
    public static PlayerStats withCounts(PlayerStats now, Counts c) {
        var o = now.overall();
        var record = new BedwarsRecord(c.finals(), c.finalDeaths(), o.wins(), o.losses(), c.beds(), c.bedsLost(), o.winstreak());
        return of(now.name(), record, now.stars(), now.sky(), now.duels());
    }

    /** What happened since base. Wins and losses come from Hypixel only; the counts from what's shown. */
    public static PlayerStats since(PlayerStats base, PlayerStats now, Counts shown) {
        var n = now.overall();
        var b = base.overall();
        var record = new BedwarsRecord(shown.finals() - b.finals(), shown.finalDeaths() - b.finalDeaths(), n.wins() - b.wins(),
                n.losses() - b.losses(), shown.beds() - b.beds(), shown.bedsLost() - b.bedsLost(), n.winstreak());
        var sky = new SkyWars(now.sky().stars() - base.sky().stars(), now.sky().all().since(base.sky().all()), "");
        var duels = new java.util.ArrayList<GameRecord>();
        for (int i = 0; i < Duels.COUNT; ++i) duels.add(now.duels().of(i).since(base.duels().of(i)));
        return of(now.name(), record, now.stars() - base.stars(), sky, new Duels(duels));
    }

    private static PlayerStats of(String name, BedwarsRecord record, double stars, SkyWars sky, Duels duels) {
        return new PlayerStats(name, "", "", PlayerStats.State.OK, "", false, true, stars, record, Bedwars.NO_MODES, sky, duels,
                PlayerStats.Extras.NONE, PlayerStats.TagState.NONE, 0);
    }
}
