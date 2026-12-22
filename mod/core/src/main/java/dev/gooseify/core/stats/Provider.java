package dev.gooseify.core.stats;

import com.google.gson.JsonElement;
import dev.gooseify.core.Clock;
import dev.gooseify.core.Settings;
import dev.gooseify.core.net.Http;
import dev.gooseify.core.util.Json;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

/** One service: when it's on, how to ask it, and what it added. */
abstract class Provider {
    static final int URCHIN = 1, XADIA = 2, WATCHER = 4, BORDIC = 8, MONTHLY = 16, PROFILE = 32;
    static final int EXTRAS = MONTHLY | PROFILE; // figures rather than tags

    enum Result { OK, SKIP, RETRY, FAIL, BAD_KEY, SPLIT }

    /** waitMs: how long the service asked to be left alone. */
    record Outcome(Result result, String error, int waitMs) {
        static final Outcome OK = new Outcome(Result.OK, "", 0);

        static Outcome fail(String why) { return new Outcome(Result.FAIL, why, 0); }
    }

    record Target(String name, String uuid) {}

    private final int bit, intervalMs, most;
    private final String name;

    private Provider(int bit, String name, int intervalMs, int most) {
        this.bit = bit;
        this.name = name;
        this.intervalMs = intervalMs;
        this.most = most;
    }

    int bit() { return bit; }
    String name() { return name; }
    int intervalMs() { return intervalMs; }
    int most() { return most; }

    abstract boolean active(Settings s);
    /** What, when it changes, means everyone should be asked again. */
    abstract String signature(Settings s);
    abstract Outcome fetch(Http http, List<Target> batch, Settings s, StatsCache cache);
    /** Without what this service added. */
    abstract PlayerStats clear(PlayerStats p);

    static List<Provider> all(Clock clock) {
        return List.of(urchin(), xadia(), watcher(), bordic(), monthly(clock), profile());
    }

    // ---- shared ----

    static Outcome failed(Http.Response r) {
        if (r.status() == 0) return new Outcome(Result.RETRY, "network: " + r.error(), 0);
        if (r.status() == 401 || r.status() == 403) return new Outcome(Result.BAD_KEY, "key refused (" + r.status() + ")", 0);
        if (r.status() == 429) return new Outcome(Result.RETRY, "rate limited", Math.clamp(r.headerInt("Retry-After"), 0, 300) * 1000);
        return Outcome.fail("HTTP " + r.status());
    }

    private static Outcome unreadable() { return Outcome.fail("unreadable reply"); }

    static PlayerStats withTags(PlayerStats s, String source, List<Tag> tags, int bit) {
        var t = s.tagState();
        var next = new java.util.ArrayList<>(t.tags());
        next.removeIf(tag -> tag.source().equals(source));
        next.addAll(tags);
        return s.withTagState(new PlayerStats.TagState(next, t.pending() & ~bit, t.failed() & ~bit, t.extrasFailed()));
    }

    private static abstract class TagProvider extends Provider {
        private final Function<Settings, String> key;

        TagProvider(int bit, String name, int intervalMs, int most, Function<Settings, String> key) {
            super(bit, name, intervalMs, most);
            this.key = key;
        }

        String key(Settings s) { return key.apply(s); }
        @Override boolean active(Settings s) { return !key(s).isEmpty(); }
        @Override String signature(Settings s) { return key(s); }

        @Override
        PlayerStats clear(PlayerStats p) {
            var t = p.tagState();
            var kept = t.tags().stream().filter(tag -> !tag.source().equals(name())).toList();
            return p.withTagState(new PlayerStats.TagState(kept, t.pending(), t.failed(), t.extrasFailed()));
        }

        void apply(StatsCache cache, Target who, List<Tag> tags) {
            cache.update(who.name(), who.uuid(), s -> withTags(s, name(), tags, bit()));
        }

        // A service that leaves someone out has nothing on them.
        Outcome applyAll(StatsCache cache, List<Target> batch, Optional<Map<String, List<Tag>>> found) {
            if (found.isEmpty()) return unreadable();
            batch.forEach(t -> apply(cache, t, found.get().getOrDefault(TagParsers.undash(t.uuid()), List.of())));
            return Outcome.OK;
        }
    }

    private static String uuids(List<Target> batch, String field, Object... more) {
        var body = Json.object(more);
        body.add(field, Json.array(batch.stream().map(Target::uuid).toList()));
        return Json.write(body);
    }

    // ---- Urchin (Coral API) ----

    private static Provider urchin() {
        return new TagProvider(URCHIN, "Urchin", 300, 100, Settings::urchinKey) {
            @Override
            Outcome fetch(Http http, List<Target> batch, Settings s, StatsCache cache) {
                var r = http.send(Http.Request.post("https://api.urchin.gg/v3/players", uuids(batch, "uuids"), Map.of("X-API-Key", key(s))));
                // For one player it doesn't like.
                if (r.status() == 400 && batch.size() > 1) return new Outcome(Result.SPLIT, "batch refused", 0);
                if (r.status() != 200) return failed(r);
                return applyAll(cache, batch, TagParsers.urchin(Json.parse(r.body())));
            }
        };
    }

    private static Provider monthly(Clock clock) {
        return new Provider(MONTHLY, "Urchin MFKDR", 600, 1) {
            @Override boolean active(Settings s) { return !s.urchinKey().isEmpty() && s.urchinMonthly(); }
            @Override String signature(Settings s) { return s.urchinMonthly() + " " + s.urchinKey(); }
            @Override PlayerStats clear(PlayerStats p) { return monthlyFigures(p, -1, -1); }

            @Override
            Outcome fetch(Http http, List<Target> batch, Settings s, StatsCache cache) {
                Target who = batch.get(0);
                var r = http.send(Http.Request.get("https://api.urchin.gg/v3/player/sessions/monthly?player=" + who.uuid(),
                        Map.of("X-API-Key", s.urchinKey())));
                if (r.status() == 404) return Outcome.OK; // no stored snapshot for this player
                if (r.status() != 200) return failed(r);
                JsonElement body = Json.parse(r.body());
                if (!Json.has(body, "delta")) return Outcome.fail("monthly reply has no delta");
                var finals = TagParsers.findDelta(Json.get(body, "delta"), "final_kills_bedwars");
                var deaths = TagParsers.findDelta(Json.get(body, "delta"), "final_deaths_bedwars");
                if (unusable(finals) || unusable(deaths) || tooOld(Json.whole(body, "from"))) return Outcome.OK;
                int f = finals.map(JsonElement::getAsInt).orElse(0), d = deaths.map(JsonElement::getAsInt).orElse(0);
                cache.update(who.name(), who.uuid(), p -> monthlyFigures(p, f, d));
                return Outcome.OK;
            }

            private boolean unusable(Optional<JsonElement> delta) {
                return delta.isPresent() && delta.get().isJsonNull();
            }

            // Measured from Urchin's last look before the month began. Long before it, this isn't a month's.
            private boolean tooOld(long from) {
                long seconds = from > 100_000_000_000L ? from / 1000 : from;
                return seconds != 0 && clock.epochSeconds() - seconds > 45L * 24 * 3600;
            }
        };
    }

    private static PlayerStats monthlyFigures(PlayerStats p, int finals, int deaths) {
        var e = p.extras();
        return p.withExtras(new PlayerStats.Extras(finals, deaths, e.pingAvg(), e.pingMin(), e.pingMax(), e.pingDay(),
                e.winstreakFromBordic(), e.winstreakApprox()));
    }

    // ---- Xadia ----

    private static Provider xadia() {
        return new TagProvider(XADIA, "Xadia", 550, 100, Settings::xadiaKey) {
            @Override String signature(Settings s) { return s.xadiaVerifiedOnly() + " " + key(s); }

            @Override
            Outcome fetch(Http http, List<Target> batch, Settings s, StatsCache cache) {
                String body = uuids(batch, "players", "verified_only", s.xadiaVerifiedOnly());
                var r = http.send(Http.Request.post("https://xadia.club/v1/players", body, Map.of("X-API-Key", key(s))));
                if (r.status() != 200) return failed(r);
                return applyAll(cache, batch, TagParsers.xadia(Json.parse(r.body())));
            }
        };
    }

    // ---- Watcher ----

    private static String dashed(String u) {
        if (u.length() != 32) return u;
        return u.substring(0, 8) + "-" + u.substring(8, 12) + "-" + u.substring(12, 16) + "-" + u.substring(16, 20) + "-" + u.substring(20);
    }

    // One at a time: its bulk lookup's reply isn't documented. By UUID, so a renamed player is still found.
    private static Provider watcher() {
        return new TagProvider(WATCHER, "Watcher", 1100, 1, Settings::watcherKey) {
            // Which way of writing UUIDs it takes isn't documented either: 400 means the other one.
            private volatile boolean dashes = true;

            @Override
            Outcome fetch(Http http, List<Target> batch, Settings s, StatsCache cache) {
                Target who = batch.get(0);
                Http.Response r = ask(http, who.uuid(), key(s));
                if (r.status() == 400) {
                    dashes = !dashes;
                    r = ask(http, who.uuid(), key(s));
                }
                if (r.status() == 404) {
                    apply(cache, who, List.of());
                    return Outcome.OK;
                }
                if (r.status() != 200) return failed(r);
                var tags = TagParsers.watcher(Json.parse(r.body()), who.uuid());
                if (tags.isEmpty()) return unreadable();
                apply(cache, who, tags.get());
                return Outcome.OK;
            }

            private Http.Response ask(Http http, String uuid, String key) {
                return http.send(Http.Request.get("https://api.watchertag.com/api/v1/blacklist/" + (dashes ? dashed(uuid) : uuid),
                        Map.of("Authorization", "Bearer " + key)));
            }
        };
    }

    // ---- Bordic ----

    private static Provider bordic() {
        return new TagProvider(BORDIC, "Bordic", 400, 1, Settings::bordicKey) {
            @Override
            Outcome fetch(Http http, List<Target> batch, Settings s, StatsCache cache) {
                Target who = batch.get(0);
                String url = "https://bordic.xyz/api/cubelify?id=" + dashed(who.uuid()) + "&key="
                        + URLEncoder.encode(key(s), StandardCharsets.UTF_8);
                var r = http.send(Http.Request.get(url, Map.of()));
                if (r.status() == 404) {
                    apply(cache, who, List.of());
                    return Outcome.OK;
                }
                if (r.status() != 200) return failed(r);
                var tags = TagParsers.bordic(Json.parse(r.body()));
                if (tags.isEmpty()) return unreadable();
                apply(cache, who, tags.get());
                return Outcome.OK;
            }
        };
    }

    // Bordic's player profile (no key): ping history recorded by its users' overlays, and a winstreak estimate.
    private static Provider profile() {
        return new Provider(PROFILE, "Bordic ping and winstreak", 400, 1) {
            @Override boolean active(Settings s) { return s.bordicWinstreak(); }
            @Override String signature(Settings s) { return Boolean.toString(s.bordicWinstreak()); }

            @Override
            PlayerStats clear(PlayerStats p) {
                var e = p.extras();
                var cleared = new PlayerStats.Extras(e.monthlyFinals(), e.monthlyFinalDeaths(), -1, -1, -1, "", false, false);
                return p.withOverall(e.winstreakFromBordic() ? p.overall().withWinstreak(-1) : p.overall(), cleared);
            }

            @Override
            Outcome fetch(Http http, List<Target> batch, Settings s, StatsCache cache) {
                Target who = batch.get(0);
                var r = http.send(Http.Request.get("https://api.bordic.xyz/v3/player/profile?uuid=" + who.uuid(), Map.of()));
                if (r.status() == 404) return Outcome.OK; // Bordic has never seen this player
                if (r.status() != 200) return failed(r);
                JsonElement data = Json.get(Json.parse(r.body()), "data");
                if (data.isJsonNull()) return Outcome.fail("profile reply has no data");
                cache.update(who.name(), who.uuid(), p -> withProfile(p, data));
                return Outcome.OK;
            }
        };
    }

    // Sections Bordic has no data for come back as {"success": false}.
    private static JsonElement section(JsonElement data, String name) {
        JsonElement s = Json.get(data, name);
        return Json.bool(s, "success", false) ? Json.get(s, "data") : com.google.gson.JsonNull.INSTANCE;
    }

    private static PlayerStats withProfile(PlayerStats p, JsonElement data) {
        var days = Json.items(section(data, "ping"));
        JsonElement newest = days.isEmpty() ? com.google.gson.JsonNull.INSTANCE : days.get(0); // newest day first
        JsonElement streak = section(data, "winstreak");
        int ws = Json.integer(streak, "winstreak", -1);
        var e = p.extras();
        // Only when Hypixel hides it.
        boolean use = ws >= 0 && (p.overall().winstreak() < 0 || e.winstreakFromBordic());
        var extras = new PlayerStats.Extras(e.monthlyFinals(), e.monthlyFinalDeaths(), Json.integer(newest, "avg", -1),
                Json.integer(newest, "min", -1), Json.integer(newest, "max", -1), Json.str(newest, "day"),
                use || e.winstreakFromBordic(), use ? Json.bool(streak, "estimated", true) : e.winstreakApprox());
        return p.withOverall(use ? p.overall().withWinstreak(ws) : p.overall(), extras);
    }
}
