package dev.gooseify.core.game;

import dev.gooseify.core.parse.ChatLines;
import dev.gooseify.core.parse.LiveGame;
import dev.gooseify.core.parse.PartyList;
import dev.gooseify.core.parse.Place;
import dev.gooseify.core.parse.Rosters;
import dev.gooseify.core.parse.TeamUpgrades;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.Hypixel;
import dev.gooseify.core.stats.Playing;
import java.util.ArrayList;
import java.util.List;

/** Where you are and who is with you. Only the thread that feeds the facade touches it. */
final class Match {
    private static final long ARRIVE_MS = 15_000;

    /** The players of this lobby or game, in /who or tab order. */
    final List<String> players = new ArrayList<>();
    final List<PartyJoin> parties = new ArrayList<>();
    final Rosters.Game roster = new Rosters.Game();
    final LiveGame live = new LiveGame();
    final PartyList party = new PartyList();
    final TeamUpgrades upgrades = new TeamUpgrades();

    Place place = Place.UNKNOWN;
    GameMode mode = GameMode.BEDWARS;
    int duel, bedwars;
    boolean teamMode, chatReadable, pregameHere, gameHere;
    String server = "";        // from "Sending you to ..."
    String sidebarServer = ""; // the sidebar's id for the server you're on; "" until it shows one
    String leftServer = "";    // its id for the last one: still shown for a moment after you've moved
    String newServer = "";     // an id that doesn't fit where you should be, seen once
    String map = "";           // from the pregame lobby; the game's own sidebar doesn't say
    private LeftGame leftGame = new LeftGame("", "", 0, TeamUpgrades.View.NONE);
    private long movedAt;

    /** The key encounters count games by: the server from "Sending you to", else the sidebar's id. */
    String gameKey() {
        return ChatLines.isGameServer(server) ? server : sidebarServer;
    }

    Playing playing(boolean modeFigures) {
        return new Playing(mode, duel, modeFigures && mode == GameMode.BEDWARS ? bedwars : 0);
    }

    /** Until the new server's sidebar arrives, the game still shows the old one's, and its tab list. */
    boolean arriving(long now) {
        if (now - movedAt > ARRIVE_MS) leftServer = ""; // back on it, then
        return sidebarServer.isEmpty() && !leftServer.isEmpty();
    }

    /** In the lobby of a game, and not on the way out of it. */
    boolean waiting(long now) { return place == Place.PREGAME && !arriving(now); }

    /** The lobby list and its parties are stale. */
    void forgetPlayers() {
        players.clear();
        parties.clear();
        roster.clear();
        live.clear();
        upgrades.clear();
        map = "";
    }

    void movedTo(String to, long now) {
        if (gameHere && !sidebarServer.isEmpty()) leftGame = new LeftGame(sidebarServer, map, bedwars, upgrades.view());
        forgetPlayers();
        bedwars = 0;
        server = to;
        if (!sidebarServer.isEmpty()) leftServer = sidebarServer;
        movedAt = now;
        sidebarServer = "";
        newServer = "";
        pregameHere = gameHere = false;
    }

    /** In a game: if it's the one you last left, what was known about it. */
    void backIn() {
        if (sidebarServer.isEmpty() || !sidebarServer.equals(leftGame.server)) return;
        if (map.isEmpty()) map = leftGame.map;
        if (bedwars == 0) bedwars = leftGame.bedwars;
        if (upgrades.view().isEmpty()) upgrades.restore(leftGame.upgrades);
        leftGame = new LeftGame("", "", 0, TeamUpgrades.View.NONE);
    }

    private record LeftGame(String server, String map, int bedwars, TeamUpgrades.View upgrades) {}

    boolean isPlayer(String name) { return players.contains(name); }

    List<Hypixel.Seen> everyone(List<Hypixel.Seen> tab) { return roster.see(tab); }
}
