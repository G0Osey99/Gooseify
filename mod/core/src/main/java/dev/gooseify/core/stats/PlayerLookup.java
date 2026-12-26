package dev.gooseify.core.stats;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import dev.gooseify.core.Clock;
import dev.gooseify.core.net.Http;
import dev.gooseify.core.stats.PlayerStats.State;
import dev.gooseify.core.util.Json;
import java.util.Map;

/** One player's lookup at Mojang and Hypixel. Blocking. */
final class PlayerLookup {
    static final String RATE_LIMITED = "rate limited";
    static final String REFUSED = "Hypixel refused your API key";

    /** player: Hypixel's "player" object (JsonNull without one). key: the API key it was asked with. */
    record Answer(PlayerStats stats, JsonElement player, String key) {}

    // What Mojang says about a name: uuid "" with no failure means no account has it.
    private record Owner(String uuid, PlayerStats failure) {}

    private final Clock clock;
    private final Http http;
    private final KeyGuard keys;
    private final RateLimit rate;

    PlayerLookup(Clock clock, Http http, KeyGuard keys, RateLimit rate) {
        this.clock = clock;
        this.http = http;
        this.keys = keys;
        this.rate = rate;
    }

    /** tabUuid: the tab list's UUID for this player, or "" if it isn't known. */
    Answer lookup(String name, String tabUuid) {
        String key = keys.key();
        PlayerStats blank = PlayerStats.blank(name, State.PENDING).withIdentity("", tabUuid, 0);
        if (key.isEmpty() || keys.refused(key)) {
            return done(blank.withOutcome(State.NO_KEY, key.isEmpty() ? "" : REFUSED, false), key);
        }
        if (!tabUuid.isEmpty() && !accountUuid(tabUuid)) return done(nick(blank), key);
        String uuid = tabUuid;
        if (uuid.isEmpty()) {
            Owner owner = owner(blank);
            if (owner.failure() != null) return done(owner.failure(), key);
            if (owner.uuid().isEmpty()) return done(nick(blank), key);
            uuid = owner.uuid();
        }
        return ask(blank.withIdentity(uuid, tabUuid, 0), key);
    }

    /** An account that's known for sure, so whatever a server lists under this name, it isn't a nick. */
    Answer lookupAccount(Hypixel.Seen account) {
        String key = keys.key();
        PlayerStats s = PlayerStats.blank(account.name(), State.PENDING).withIdentity(account.uuid(), "", 0);
        if (key.isEmpty() || keys.refused(key)) return done(s.withOutcome(State.NO_KEY, key.isEmpty() ? "" : REFUSED, false), key);
        return ask(s, key);
    }

    private static Answer done(PlayerStats stats, String key) {
        return new Answer(stats, JsonNull.INSTANCE, key);
    }

    // Real accounts have version 4 UUIDs.
    static boolean accountUuid(String uuid) {
        return uuid.length() == 32 && uuid.charAt(12) == '4';
    }

    // Whoever is behind it stays unknown, here and to the tag services.
    private PlayerStats nick(PlayerStats s) {
        return s.withIdentity("", s.tabUuid(), clock.epochSeconds()).withOutcome(State.NICKED, "", false);
    }

    private Owner owner(PlayerStats s) {
        var reply = http.send(Http.Request.get("https://api.mojang.com/users/profiles/minecraft/" + s.name(), Map.of()));
        if (reply.status() == 204 || reply.status() == 404) return new Owner("", null);
        if (reply.status() != 200) return new Owner("", failure(s, "Mojang", reply.status()));
        String uuid = Json.str(Json.parse(reply.body()), "id");
        if (!uuid.isEmpty()) return new Owner(uuid, null);
        keys.trouble("Bad Mojang reply");
        return new Owner("", s.withOutcome(State.ERROR, "Bad Mojang reply", false));
    }

    private PlayerStats failure(PlayerStats s, String service, int status) {
        boolean down = status == 0 || status >= 500;
        String error = status == 0 ? "No connection" : status >= 500 ? service + " is down" : service + " error " + status;
        // Mojang not liking one name says nothing about the service.
        if (down || service.equals("Hypixel")) keys.trouble(error);
        return s.withOutcome(State.ERROR, error, down);
    }

    private Answer ask(PlayerStats s, String key) {
        if (!rate.acquire()) return done(s.withOutcome(State.ERROR, RATE_LIMITED, false), key);
        var reply = http.send(Http.Request.get("https://api.hypixel.net/v2/player?uuid=" + s.uuid(), Map.of("API-Key", key)));
        rate.note(reply, key.equals(keys.key()));
        if (reply.status() == 403) {
            keys.refuse(key);
            return done(s.withOutcome(State.NO_KEY, REFUSED, false), key);
        }
        if (reply.status() == 429) return done(s.withOutcome(State.ERROR, RATE_LIMITED, false), key);
        if (reply.status() != 200) return done(failure(s, "Hypixel", reply.status()), key);
        JsonElement body = Json.parse(reply.body());
        if (!body.isJsonObject()) {
            keys.trouble("Bad Hypixel reply");
            return done(s.withOutcome(State.ERROR, "Bad Hypixel reply", false), key);
        }
        keys.answered(key);
        return read(s, Json.get(body, "player"), key);
    }

    private Answer read(PlayerStats s, JsonElement player, String key) {
        // Everyone in a game has played on Hypixel, under the name they're shown with. If this account hasn't, it's a
        // nick, unless Mojang says the name really is theirs (they've just changed it).
        if (!s.tabUuid().isEmpty() && !Json.str(player, "displayname").equalsIgnoreCase(s.name())) {
            Owner owner = owner(s);
            if (owner.failure() != null) return done(owner.failure().withIdentity("", s.tabUuid(), 0), key);
            if (!owner.uuid().equals(s.tabUuid())) return done(nick(s), key);
        }
        return new Answer(figures(s, player), player, key);
    }

    private PlayerStats figures(PlayerStats s, JsonElement player) {
        // A real account that has never joined Hypixel has no player, and so all zeros.
        JsonElement stats = Json.get(player, "stats");
        return new PlayerStats(s.name(), s.uuid(), s.tabUuid(), State.OK, "", false, true,
                player.isJsonObject() ? HypixelReply.stars(stats) : 0,
                player.isJsonObject() ? HypixelReply.bedwars(stats, "") : BedwarsRecord.NONE,
                player.isJsonObject() ? HypixelReply.bedwarsModes(stats) : Bedwars.NO_MODES,
                player.isJsonObject() ? HypixelReply.skywars(stats) : SkyWars.NONE,
                player.isJsonObject() ? HypixelReply.duels(stats) : Duels.NONE,
                PlayerStats.Extras.NONE, PlayerStats.TagState.NONE, clock.epochSeconds());
    }
}
