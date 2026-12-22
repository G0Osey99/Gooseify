package dev.gooseify.core.stats;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.gooseify.core.util.Json;
import java.util.ArrayList;
import java.util.List;

/** For the disk cache and the session file. */
final class StatsJson {
    private StatsJson() {}

    static JsonElement record(GameRecord r) {
        return Json.array(List.of(r.wins(), r.losses(), r.kills(), r.deaths(), r.winstreak(), r.bestWinstreak()));
    }

    static GameRecord record(JsonElement j) {
        int[] v = {0, 0, 0, 0, -1, -1};
        var items = Json.items(j);
        for (int i = 0; i < v.length && i < items.size(); ++i) if (Json.isNumber(items.get(i))) v[i] = items.get(i).getAsInt();
        return new GameRecord(v[0], v[1], v[2], v[3], v[4], v[5]);
    }

    static JsonElement duels(Duels d) {
        JsonObject out = new JsonObject();
        for (int i = 0; i < Duels.COUNT; ++i) {
            GameRecord r = d.of(i);
            if (r.games() != 0 || r.kills() != 0 || r.deaths() != 0) out.add(Duels.id(i), record(r));
        }
        return out;
    }

    static Duels duels(JsonElement j) {
        List<GameRecord> types = new ArrayList<>();
        for (int i = 0; i < Duels.COUNT; ++i) {
            // Not there: never played.
            types.add(Json.has(j, Duels.id(i)) ? record(Json.get(j, Duels.id(i))) : new GameRecord(0, 0, 0, 0, 0, 0));
        }
        return new Duels(types);
    }

    static JsonObject bedwars(BedwarsRecord r) {
        return Json.object("finals", r.finals(), "finalDeaths", r.finalDeaths(), "wins", r.wins(), "losses", r.losses(),
                "beds", r.beds(), "bedsLost", r.bedsLost(), "ws", r.winstreak());
    }

    static BedwarsRecord bedwars(JsonElement j) {
        return new BedwarsRecord(Json.integer(j, "finals", 0), Json.integer(j, "finalDeaths", 0), Json.integer(j, "wins", 0),
                Json.integer(j, "losses", 0), Json.integer(j, "beds", 0), Json.integer(j, "bedsLost", 0),
                Json.integer(j, "ws", -1));
    }

    static JsonElement modes(List<BedwarsRecord> modes) {
        JsonObject out = new JsonObject();
        for (int i = 1; i < Bedwars.MODES; ++i) {
            if (!modes.get(i).equals(BedwarsRecord.NONE)) out.add(Bedwars.KEYS[i], bedwars(modes.get(i)));
        }
        return out;
    }

    static List<BedwarsRecord> modes(JsonElement j) {
        List<BedwarsRecord> out = new ArrayList<>(Bedwars.NO_MODES);
        for (int i = 1; i < Bedwars.MODES; ++i) out.set(i, bedwars(Json.get(j, Bedwars.KEYS[i])));
        return List.copyOf(out);
    }

    private static JsonObject tag(Tag t) {
        return Json.object("source", t.source(), "short", t.shortText(), "label", t.label(), "reason", t.reason(),
                "color", t.color(), "verified", t.verified(), "info", t.info(), "legendBadge", t.legendBadge(),
                "legendText", t.legendText());
    }

    private static Tag tag(JsonElement t) {
        return new Tag(Json.str(t, "source"), Json.str(t, "short"), Json.str(t, "label"), Json.str(t, "reason"),
                Json.integer(t, "color", 0xFF5555), Json.bool(t, "verified", true), Json.bool(t, "info", false),
                Json.str(t, "legendBadge"), Json.str(t, "legendText"));
    }

    static JsonObject player(PlayerStats s) {
        var e = s.extras();
        JsonObject out = Json.object("name", s.name(), "uuid", s.uuid(), "nicked", s.state() == PlayerStats.State.NICKED,
                "stars", s.stars(), "bedwars", bedwars(s.overall()), "bedwarsModes", modes(s.modes()),
                "skywars", Json.object("stars", s.sky().stars(), "shown", s.sky().shown(), "all", record(s.sky().all())),
                "duels", duels(s.duels()), "fetchedAt", s.fetchedAt());
        out.add("extras", Json.object("monthlyFinals", e.monthlyFinals(), "monthlyFinalDeaths", e.monthlyFinalDeaths(),
                "pingAvg", e.pingAvg(), "pingMin", e.pingMin(), "pingMax", e.pingMax(), "pingDay", e.pingDay(),
                "winstreakFromBordic", e.winstreakFromBordic(), "winstreakApprox", e.winstreakApprox()));
        out.add("tags", Json.array(s.tags().stream().map(StatsJson::tag).toList()));
        return out;
    }

    /** Null if it was saved by a version that didn't have every mode. */
    static PlayerStats player(JsonElement j) {
        if (!Json.has(j, "skywars") || !Json.has(j, "duels") || !Json.has(j, "bedwarsModes") || !Json.has(j, "bedwars")) return null;
        JsonElement sw = Json.get(j, "skywars"), e = Json.get(j, "extras");
        var extras = new PlayerStats.Extras(Json.integer(e, "monthlyFinals", -1), Json.integer(e, "monthlyFinalDeaths", -1),
                Json.integer(e, "pingAvg", -1), Json.integer(e, "pingMin", -1), Json.integer(e, "pingMax", -1),
                Json.str(e, "pingDay"), Json.bool(e, "winstreakFromBordic", false), Json.bool(e, "winstreakApprox", false));
        var tags = Json.items(Json.get(j, "tags")).stream().filter(JsonElement::isJsonObject).map(StatsJson::tag).toList();
        var state = Json.bool(j, "nicked", false) ? PlayerStats.State.NICKED : PlayerStats.State.OK;
        return new PlayerStats(Json.str(j, "name"), Json.str(j, "uuid"), "", state, "", false, true, Json.num(j, "stars", 0),
                bedwars(Json.get(j, "bedwars")), modes(Json.get(j, "bedwarsModes")),
                new SkyWars(Json.num(sw, "stars", 0), record(Json.get(sw, "all")), Json.str(sw, "shown")),
                duels(Json.get(j, "duels")), extras, new PlayerStats.TagState(tags, 0, 0, 0), Json.whole(j, "fetchedAt"));
    }
}
