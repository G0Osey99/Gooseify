package dev.gooseify.client.hypixel;

import dev.gooseify.core.data.Quests;
import dev.gooseify.core.data.SessionView;
import dev.gooseify.core.data.SessionView.GameTime;
import dev.gooseify.core.game.LobbyRow;
import dev.gooseify.core.game.Rows;
import dev.gooseify.core.game.Snapshot;
import dev.gooseify.core.parse.Generators.Generator;
import dev.gooseify.core.parse.LiveGame;
import dev.gooseify.core.parse.Place;
import dev.gooseify.core.parse.Sidebar;
import dev.gooseify.core.parse.TeamUpgrades;
import dev.gooseify.core.stats.Bedwars;
import dev.gooseify.core.stats.BedwarsRecord;
import dev.gooseify.core.stats.Duels;
import dev.gooseify.core.stats.GameRecord;
import dev.gooseify.core.stats.Health;
import dev.gooseify.core.stats.PlayerStats;
import dev.gooseify.core.stats.PlayerStats.Extras;
import dev.gooseify.core.stats.PlayerStats.State;
import dev.gooseify.core.stats.PlayerStats.TagState;
import dev.gooseify.core.stats.Playing;
import dev.gooseify.core.stats.SkyWars;
import dev.gooseify.core.stats.Tag;

import java.util.Collections;
import java.util.List;

/** A made-up game, so the HUDs have something to show while you place them. */
final class Sample {
    private static Snapshot snapshot;

    private Sample() {
    }

    static Snapshot snapshot() {
        if (snapshot == null) snapshot = make();
        return snapshot;
    }

    private static PlayerStats player(String name, State state, int stars, BedwarsRecord bed, int ping, Tag... tags) {
        GameRecord game = new GameRecord(bed.wins() / 2, bed.losses() * 2, bed.finals() / 2, bed.finalDeaths(), bed.winstreak(), bed.winstreak() + 9);
        return new PlayerStats(name, "", "", state, "", false, true, stars, bed, Collections.nCopies(Bedwars.MODES, bed),
                new SkyWars(stars / 14 + 3, game, ""), new Duels(Collections.nCopies(Duels.COUNT, game)),
                new Extras(bed.finals() / 12, bed.finalDeaths() / 14, ping, ping, ping, "", false, false),
                new TagState(List.of(tags), 0, 0, 0), 1);
    }

    private static BedwarsRecord bed(int finals, int finalDeaths, int wins, int losses, int streak) {
        return new BedwarsRecord(finals, finalDeaths, wins, losses, wins * 2, losses + wins / 3, streak);
    }

    private static Snapshot make() {
        PlayerStats you = player("Gooseling", State.OK, 212, bed(4120, 1630, 1310, 880, 4), 38);
        Tag avoid = Tag.of("You", "Avoid", "Avoid", "", 0xFF5555), sniper = Tag.of("Urchin", "S", "Sniper", "", 0xFFAA00);
        List<LobbyRow> rows = List.of(
                new LobbyRow(you, 'c', 'R', 38, true, false, false, false, 0, 0),
                new LobbyRow(player("PondPatroller", State.OK, 96, bed(610, 590, 240, 310, 0), 61), 'c', 'R', 61, false, true, false, false, 0, 41),
                new LobbyRow(player("VoidWaddler", State.OK, 1184, bed(51200, 3920, 9640, 2210, 37), 24, sniper), '9', 'B', 24, false, false, false, false, 0, 0),
                new LobbyRow(player("MidIsMine_404", State.OK, 402, bed(9880, 2400, 2110, 1300, 6), 92), '9', 'B', 92, false, false, false, false, 0, 1),
                new LobbyRow(player("DowntimeDuck", State.OK, 58, bed(210, 330, 70, 150, -1), 140, avoid), 'a', 'G', 140, false, false, true, false, 0, 3),
                new LobbyRow(PlayerStats.blank("TwoBlocksWide_", State.NICKED), 'a', 'G', 1, false, false, true, false, 0, 0),
                new LobbyRow(player("GanderGambit", State.OK, 1035, bed(22100, 2950, 4810, 1720, 12), 47), 'e', 'Y', 47, false, false, false, false, 3, 0),
                new LobbyRow(PlayerStats.blank("MossyMallard_3", State.PENDING), 'e', 'Y', 75, false, false, false, false, 0, 0));
        List<Sidebar.Team> beds = List.of(new Sidebar.Team('R', true, 0, true), new Sidebar.Team('B', true, 0, false),
                new Sidebar.Team('G', false, 0, false), new Sidebar.Team('Y', false, 2, false));
        GameRecord today = new GameRecord(9, 5, 31, 14, 4, 13);
        PlayerStats delta = new PlayerStats("Gooseling", "", "", State.OK, "", false, true, 0, new BedwarsRecord(46, 14, 11, 6, 19, 7, 4),
                Collections.nCopies(Bedwars.MODES, BedwarsRecord.NONE), new SkyWars(0, today, ""),
                new Duels(Collections.nCopies(Duels.COUNT, today)), Extras.NONE, TagState.NONE, 1);
        SessionView session = new SessionView(true, "", 3 * 3600 + 14 * 60 + 9, 12, true, you, delta,
                List.of(new GameTime(17, 17 * 772), new GameTime(17, 17 * 251), new GameTime(14, 14 * 118)), false);
        Quests.View quests = new Quests.View(true, "", List.of(
                new Quests.Quest("First Win of the Day", "", false, Quests.Status.DONE, 1, 1),
                new Quests.Quest("One More Game", "", false, Quests.Status.ACTIVE, 1, 2),
                new Quests.Quest("Bed Removal Co.", "", false, Quests.Status.ACTIVE, 4, 6),
                new Quests.Quest("Weekly Bed Wars Wins", "", true, Quests.Status.ACTIVE, 31, 50),
                new Quests.Quest("Weekly Final Killer", "", true, Quests.Status.NOT_STARTED, 0, 250)));
        Playing playing = Playing.OVERALL;
        return new Snapshot(Place.GAME, playing, "m12A", rows, Rows.teams(rows, playing, beds), Rows.summary(rows, playing), List.of(), beds,
                "Emerald II", 82, 638, new Generator(4, 18, "II", false), new Generator(2, 41, "I", true), new LiveGame.Tally(9, 3, 1), "Lighthouse", 111,
                TeamUpgrades.View.NONE,
                session, quests, Health.OFF, List.of(), false, false, false);
    }
}
