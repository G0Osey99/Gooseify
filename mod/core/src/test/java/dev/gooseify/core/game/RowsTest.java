package dev.gooseify.core.game;

import static org.junit.jupiter.api.Assertions.*;

import dev.gooseify.core.Settings;
import dev.gooseify.core.parse.Sidebar;
import dev.gooseify.core.stats.BedwarsRecord;
import dev.gooseify.core.stats.Duels;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.GameRecord;
import dev.gooseify.core.stats.PlayerStats;
import dev.gooseify.core.stats.Playing;
import dev.gooseify.core.stats.SkyWars;
import dev.gooseify.core.stats.Tag;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RowsTest {
    private static PlayerStats player(String name, PlayerStats.State state, int finals, double stars, boolean tagged) {
        var tags = tagged ? List.of(Tag.of("x", "x", "x", "", 0)) : List.<Tag>of();
        var b = PlayerStats.blank(name, state);
        return new PlayerStats(name, "", "", state, "", false, true, stars, new BedwarsRecord(finals, 1, 0, 0, 0, 0, -1),
                b.modes(), b.sky(), b.duels(), b.extras(), new PlayerStats.TagState(tags, 0, 0, 0), 0);
    }

    private static final PlayerStats WEAK = player("w", PlayerStats.State.OK, 1, 900, true);
    private static final PlayerStats STRONG = player("s", PlayerStats.State.OK, 9, 100, false);
    private static final PlayerStats NICK = player("n", PlayerStats.State.NICKED, 0, 0, false);
    private static final PlayerStats WAITING = player("-", PlayerStats.State.PENDING, 0, 0, false);
    private static final PlayerStats VETERAN = player("v", PlayerStats.State.OK, 8, 900, false);

    private static LobbyRow row(PlayerStats s, char color, char letter, boolean self) {
        return new LobbyRow(s, color, letter, -1, self, false, false, false, 0, 0);
    }

    private static LobbyRow row(PlayerStats s) { return row(s, (char) 0, (char) 0, false); }
    private static LobbyRow row(PlayerStats s, char color) { return row(s, color, (char) 0, false); }

    private static String names(List<LobbyRow> rows) {
        return String.join("", rows.stream().map(LobbyRow::name).toList());
    }

    private static String order(Rows.Order by) {
        return names(Rows.sort(List.of(row(WAITING), row(WEAK), row(NICK), row(STRONG)), by, Playing.OVERALL));
    }

    @Test
    void sorting() {
        assertEquals("nsw-", order(Rows.Order.RATIO));
        assertEquals("nws-", order(Rows.Order.EXPERIENCE));
        assertEquals("wns-", order(Rows.Order.TAGGED));
    }

    private static List<Rows.Team> teams(LobbyRow... rows) {
        return Rows.teams(List.of(rows), Playing.OVERALL, List.of());
    }

    @Test
    void teamsAndSummary() {
        var teams = teams(row(WEAK, 'c', 'R', true), row(STRONG, 'c', 'R', false), row(STRONG, '9', 'B', false),
                row(NICK, '9', 'B', false));
        assertEquals(2, teams.size());
        assertEquals('B', teams.get(0).letter());
        assertEquals(9.0, teams.get(0).ratio());
        assertEquals(1, teams.get(0).known());
        assertEquals(5.0, teams.get(1).ratio());
        assertTrue(teams.get(1).self() && !teams.get(0).self());
        assertTrue(teams.get(0).strongest() && !teams.get(1).strongest());
        LobbyRow[] close = {row(STRONG, 'c'), row(STRONG, 'c'), row(VETERAN, '9'), row(VETERAN, '9')};
        assertEquals('9', teams(close).get(0).color()); // stars count too
        assertFalse(teams(close[0], close[1], close[2], close[3], row(WAITING, 'a')).get(0).strongest());
        assertFalse(teams(row(WEAK, 'c'), row(WEAK, 'c'), row(WEAK, '9')).get(0).strongest());
        var lobby = Rows.summary(List.of(row(STRONG, (char) 0, (char) 0, true), row(WEAK), row(VETERAN), row(NICK), row(WAITING)),
                Playing.OVERALL);
        assertEquals(4, lobby.players());
        assertEquals(2, lobby.known());
        assertEquals(4.5, lobby.ratio());
        assertEquals(900.0, lobby.experience());
        assertTrue(lobby.tagged() == 1 && lobby.nicked() == 1);
        assertEquals(0, Rows.summary(List.of(), Playing.OVERALL).known());
    }

    @Test
    void solosHaveTeamsOnlyWithBeds() {
        var rows = List.of(row(WEAK, 'c', 'R', false), row(STRONG, '9', 'B', false));
        assertTrue(Rows.teams(rows, Playing.OVERALL, List.of()).isEmpty());
        var solos = Rows.teams(rows, Playing.OVERALL,
                List.of(new Sidebar.Team('R', true, 0, false), new Sidebar.Team('B', false, 0, false)));
        assertEquals(2, solos.size());
        assertTrue(solos.get(0).letter() == 'R' && solos.get(0).bed() && solos.get(0).known() == 0);
        assertTrue(!solos.get(0).strongest() && solos.get(1).out());
    }

    private static PlayerStats fighter(String name, int kills, double stars, int wins, int losses) {
        var types = new ArrayList<>(Duels.NONE.types());
        types.set(Duels.typeFrom("bridge"), new GameRecord(wins, losses, 0, 0, -1, -1));
        var b = PlayerStats.blank(name, PlayerStats.State.OK);
        return new PlayerStats(name, "", "", b.state(), "", false, true, 0, b.overall(), b.modes(),
                new SkyWars(stars, new GameRecord(0, 0, kills, 1, -1, -1), ""), new Duels(types), b.extras(), b.tagState(), 0);
    }

    @Test
    void eachModeByItsOwnFigures() {
        var a = fighter("a", 9, 5, 100, 100);
        var b = fighter("b", 2, 50, 60, 10);
        var sky = new Playing(GameMode.SKYWARS, 0, 0);
        var bridge = new Playing(GameMode.DUELS, Duels.typeFrom("bridge"), 0);
        var two = List.of(row(a), row(b));
        assertEquals("ab", names(Rows.sort(two, Rows.Order.RATIO, sky)));
        assertEquals("ba", names(Rows.sort(two, Rows.Order.EXPERIENCE, sky)));
        assertEquals("ba", names(Rows.sort(two, Rows.Order.RATIO, bridge)));
        assertEquals("ab", names(Rows.sort(two, Rows.Order.EXPERIENCE, bridge)));
        var doubles = List.of(row(a, 'a', (char) 0, true), row(b, 'c'), row(b, 'c'));
        assertEquals(6.0, Rows.teams(doubles, bridge, List.of()).get(0).ratio());
        assertTrue(Rows.teams(doubles, sky, List.of()).isEmpty());
    }

    @Test
    void orderHoldsWhileStatsArrive() {
        var a = player("a", PlayerStats.State.OK, 1, 100, false);
        var b = player("b", PlayerStats.State.PENDING, 0, 0, false);
        var c = player("c", PlayerStats.State.PENDING, 0, 0, false);
        var steady = new SteadyOrder();
        var in = new ArrayList<>(List.of(a, b, c));
        assertEquals("abc", steady(steady, in, Rows.Order.RATIO, 1000));
        in.set(1, player("b", PlayerStats.State.OK, 9, 5, false));
        assertEquals("abc", steady(steady, in, Rows.Order.RATIO, 1500));
        assertEquals("abc", steady(steady, in, Rows.Order.EXPERIENCE, 1600));
        assertEquals("bac", steady(steady, in, Rows.Order.RATIO, 1700));
        in.add(0, player("d", PlayerStats.State.OK, 20, 5, false));
        assertEquals("bacd", steady(steady, in, Rows.Order.RATIO, 1800));
        assertEquals("dbac", steady(steady, in, Rows.Order.RATIO, 4000));
        in.set(3, player("c", PlayerStats.State.OK, 99, 5, false));
        assertEquals("cdba", steady(steady, in, Rows.Order.RATIO, 4100));
    }

    private static String steady(SteadyOrder order, List<PlayerStats> in, Rows.Order by, long ms) {
        return names(order.sort(in.stream().map(RowsTest::row).toList(), by, Playing.OVERALL, ms));
    }

    @Test
    void theRealThingStartsAndStops(@TempDir Path folder) {
        var core = GooseifyCore.create(folder, () -> Settings.builder().build(), "1.0.0");
        core.setSelf("Goose");
        core.tick();
        assertNotNull(core.snapshot());
        core.close();
    }
}
