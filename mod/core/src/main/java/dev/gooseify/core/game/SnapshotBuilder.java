package dev.gooseify.core.game;

import dev.gooseify.core.data.GeneratorTimes;
import dev.gooseify.core.data.Heights;
import dev.gooseify.core.data.Quests;
import dev.gooseify.core.parse.Generators;
import dev.gooseify.core.parse.Place;
import dev.gooseify.core.parse.Sidebar;
import dev.gooseify.core.stats.Bedwars;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.Playing;
import java.util.List;

final class SnapshotBuilder {
    private static final long NO_SIDEBAR_MS = 5000;

    private final Services services;
    private final Match match;
    private final TabFlow tab;
    private final Quests quests;
    private final Heights heights;
    private final GeneratorTimes times;
    private final Generators.Clock diamondClock = new Generators.Clock(true), emeraldClock = new Generators.Clock(false);
    private Generators.Generator diamond = Generators.Generator.NONE, emerald = Generators.Generator.NONE;
    private Sidebar sidebar = Sidebar.NONE;
    private long sidebarAt;

    SnapshotBuilder(Services services, Match match, TabFlow tab, Quests quests, Heights heights, GeneratorTimes times) {
        this.services = services;
        this.match = match;
        this.tab = tab;
        this.quests = quests;
        this.heights = heights;
        this.times = times;
    }

    void sidebar(Sidebar read) {
        long now = services.clock().millis();
        // No sidebar for a moment: the game is still on.
        if (read.place() == Place.UNKNOWN && now - sidebarAt < NO_SIDEBAR_MS) return;
        sidebarAt = now;
        sidebar = read;
        if (read.place() == Place.GAME || read.place() == Place.UNKNOWN) return;
        diamondClock.reset();
        emeraldClock.reset();
        diamond = emerald = Generators.Generator.NONE;
    }

    void floatingTexts(List<Generators.FloatingText> texts, Playing now) {
        if (match.place != Place.GAME || now.mode() != GameMode.BEDWARS) return;
        var read = Generators.read(texts);
        long at = services.clock().millis();
        diamond = generator(diamondClock, true, read.diamond(), sidebar.diamondTier(), at);
        emerald = generator(emeraldClock, false, read.emerald(), sidebar.emeraldTier(), at);
    }

    private Generators.Generator generator(Generators.Clock clock, boolean isDiamond, Generators.Generator read, int tier, long at) {
        var scheduled = Generators.Scheduled.UNKNOWN;
        // Dreams, Castle and private games can have timetables of their own.
        if (match.bedwars > 0 && !sidebar.dream() && !sidebar.privateGame()) {
            int teams = Bedwars.teams(match.bedwars);
            if (read.count() > 0) times.saw(isDiamond, teams, sidebar.gameTime(), read.seconds(), at);
            scheduled = times.next(isDiamond, teams, sidebar.gameTime());
        }
        return clock.update(read, tier, sidebar.teams() <= 4, at, scheduled);
    }

    Snapshot build(Playing playing) {
        List<LobbyRow> rows = match.players.stream().map(this::row).toList();
        var hypixel = services.hypixel();
        return new Snapshot(match.place, playing, match.server, rows, Rows.teams(rows, playing, sidebar.beds()),
                Rows.summary(rows, playing), List.copyOf(match.parties), sidebar.beds(), sidebar.event(), sidebar.eventIn(),
                sidebar.gameTime(), diamond, emerald, match.live.yours(), match.map, match.place == Place.GAME ? heights.limit(playing, match.map) : 0, match.upgrades.view(),
                services.session().view(), quests.view(),
                hypixel.health(), hypixel.serviceStatus(), hypixel.keyMissing(), hypixel.keyRefused(), services.notes().unsaved());
    }

    private LobbyRow row(String name) {
        var stats = services.player(name);
        var mark = tab.mark(name);
        boolean self = name.equals(services.session().self());
        int before = self || !stats.resolved() ? 0 : services.encounters().timesBefore(name, stats.uuid(), match.gameKey());
        return new LobbyRow(stats, mark.color(), mark.letter(), tab.ping(name), self, match.party.has(name), match.live.out(name),
                match.roster.away(name), match.live.respawnIn(name, services.clock().millis()), before);
    }
}
