package dev.gooseify.core.game;

import dev.gooseify.core.parse.Place;
import dev.gooseify.core.parse.Rosters;
import dev.gooseify.core.parse.Sidebar;
import dev.gooseify.core.stats.Duels;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.Hypixel;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** The game's players from the tab list, once it holds their real names. */
final class TabFlow {
    /** A player's team: its colour code and letter, 0 if not given out. */
    record Mark(char color, char letter) {
        static final Mark NONE = new Mark((char) 0, (char) 0);
    }

    private static final long HAND_OVER_MS = 3000;
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

    private final Services services;
    private final Match match;
    private final Lookups lookups;
    private final Rosters.Teams teamRoster = new Rosters.Teams();
    private final Map<String, Mark> marks = new HashMap<>();
    private final Map<String, Integer> pings = new HashMap<>();
    private final Set<String> startNames = new HashSet<>(); // the scrambled ones, to tell when they're gone
    private List<TabEntry> entries = List.of();
    private List<Hypixel.Seen> last = List.of();
    private String teamsServer = "", startServer = "", carded = "";
    private long gameSince = -1, namesAt = -1;
    private boolean handedOver;

    TabFlow(Services services, Match match, Lookups lookups) {
        this.services = services;
        this.match = match;
        this.lookups = lookups;
    }

    Mark mark(String name) { return marks.getOrDefault(name, Mark.NONE); }
    int ping(String name) { return pings.getOrDefault(name, -1); }

    void entries(List<TabEntry> list) {
        entries = List.copyOf(list);
        list.forEach(e -> pings.put(e.name(), e.ping()));
    }

    /** After each sidebar reading. */
    void update(Sidebar sidebar) {
        forgetTeams(sidebar);
        if (match.place == Place.GAME) inGame(sidebar);
        else outOfGame(sidebar);
    }

    private void forgetTeams(Sidebar s) {
        if (s.place() != Place.HUB && s.place() != Place.PREGAME && (s.serverId().isEmpty() || s.serverId().equals(teamsServer))) return;
        marks.clear();
        teamRoster.clear();
        teamsServer = s.serverId();
    }

    private void outOfGame(Sidebar s) {
        if (match.place != Place.UNKNOWN) {
            gameSince = -1;
            handedOver = false;
        }
        if (match.place == Place.HUB) startNames.clear();
        if (match.place != Place.PREGAME) return;
        long now = services.clock().millis();
        if (namesAt >= 0 && now - namesAt < 1000 && startServer.equals(s.serverId())) return;
        namesAt = now;
        startServer = s.serverId();
        startNames.clear();
        players(false).forEach(p -> startNames.add(p.name()));
        marks.clear(); // of scrambled names
    }

    // For a moment after a game starts the tab list still holds the scrambled pregame names. Once none of them is left
    // (yours and your party's aren't scrambled), the list is the real one; 3 s in, it's used regardless.
    private void inGame(Sidebar s) {
        // Bed Wars and its duels: the only games with shop NPCs, and a letter on every player.
        boolean shops = s.mode() == GameMode.BEDWARS || Duels.id(s.duel()).equals("bedwars");
        if (!shops) teamRoster.clear();
        List<Hypixel.Seen> players = players(shops);
        long now = services.clock().millis();
        if (gameSince < 0 || (!s.serverId().isEmpty() && !startServer.equals(s.serverId()))) start(s, players, now);
        String self = services.session().listedAs();
        boolean same = players.stream().anyMatch(p -> !p.name().equals(self) && !match.party.has(p.name()) && startNames.contains(p.name()));
        boolean swapped = startNames.size() >= 2 && !same && players.size() + 1 >= startNames.size();
        // Without teams yet, the shop NPCs couldn't be told from players.
        if (now - gameSince >= HAND_OVER_MS || (swapped && (teamRoster.known() || !shops))) {
            handedOver = true;
            handOver(players);
        }
    }

    private void start(Sidebar s, List<Hypixel.Seen> players, long now) {
        gameSince = now;
        handedOver = false;
        if (!startServer.equals(s.serverId())) startNames.clear(); // from another game
        startServer = s.serverId();
        if (startNames.isEmpty()) players.forEach(p -> startNames.add(p.name()));
    }

    // Sorted by name, so an unchanged list compares equal. shops: there may be shop NPCs to leave out.
    private List<Hypixel.Seen> players(boolean shops) {
        List<Hypixel.Seen> out = new ArrayList<>();
        for (TabEntry e : entries) {
            String uuid = e.uuid().replace("-", "");
            // Hub NPCs are fake players with version-2 UUIDs.
            if (!NAME.matcher(e.name()).matches() || (match.place == Place.HUB && uuid.length() == 32 && uuid.charAt(12) == '2')) continue;
            remember(e.name(), new Mark(Sidebar.teamColor(e.formatted()), Sidebar.teamLetter(e.formatted())));
            if (shops) teamRoster.see(e.name(), Sidebar.teamLetter(e.formatted()));
            out.add(new Hypixel.Seen(e.name(), uuid));
        }
        String self = services.session().listedAs();
        out.removeIf(p -> !teamRoster.isPlayer(p.name(), mark(p.name()).letter(), self));
        out.sort(Comparator.comparing(Hypixel.Seen::name));
        return out;
    }

    // Someone who is dead has left the list, or has no team in it, but still belongs to theirs.
    private void remember(String name, Mark mark) {
        if (mark.letter() != 0 || mark(name).letter() == 0) marks.put(name, mark);
    }

    private void handOver(List<Hypixel.Seen> players) {
        if (match.arriving(services.clock().millis())) return; // the lobby you left
        List<Hypixel.Seen> everyone = match.everyone(players);
        List<String> names = everyone.stream().map(Hypixel.Seen::name).toList();
        if (names.equals(match.players) && everyone.equals(last)) return;
        last = everyone;
        match.players.clear();
        match.players.addAll(names);
        services.hypixel().setLobby(everyone);
        showOpponent(names);
    }

    // A duel against one player: their stats in chat, once per game.
    private void showOpponent(List<String> names) {
        if (!services.settings().duelCard() || match.mode != GameMode.DUELS || names.size() != 2) return;
        String self = services.session().listedAs(), key = match.gameKey();
        if (names.get(0).equals(self) == names.get(1).equals(self) || key.isEmpty() || key.equals(carded)) return;
        carded = key;
        lookups.card(names.get(names.get(0).equals(self) ? 1 : 0));
    }
}
