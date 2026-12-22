package dev.gooseify.core.game;

import dev.gooseify.core.parse.Sidebar;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.PlayerStats;
import dev.gooseify.core.stats.Playing;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Ordering a lobby, its teams and its summary. */
public final class Rows {
    public enum Order { TEAM, RATIO, EXPERIENCE, TAGGED }

    /**
     * ratio, experience: averages over known players. strength: average of ratio squared times experience. live: the
     * sidebar says how the team stands. strongest: only once every player is in.
     */
    public record Team(char color, char letter, int players, int known, double ratio, double experience, double strength,
            boolean self, boolean live, boolean bed, int left, boolean strongest) {
        public boolean out() { return live && !bed && left <= 0; }
    }

    /** The lobby without you. */
    public record Summary(int players, int known, int tagged, int nicked, double ratio, double experience) {
        public static final Summary NONE = new Summary(0, 0, 0, 0, 0, 0);
    }

    private Rows() {}

    static boolean tagged(PlayerStats s) {
        return s.tags().stream().anyMatch(t -> !t.info() && t.verified());
    }

    private static int rank(PlayerStats s) {
        return s.state() == PlayerStats.State.NICKED ? 0 : s.state() == PlayerStats.State.OK ? 1 : 2;
    }

    public static List<LobbyRow> sort(List<LobbyRow> rows, Order order, Playing now) {
        Comparator<LobbyRow> by = Comparator.comparingInt(r -> rank(r.stats()));
        by = by.thenComparing(Comparator.<LobbyRow>comparingDouble(
                r -> order == Order.EXPERIENCE ? r.stats().experience(now) : r.stats().ratio(now)).reversed());
        // Teams together; players without a team last.
        if (order == Order.TEAM) by = Comparator.<LobbyRow>comparingInt(r -> r.teamColor() == 0 ? 0x10000 : r.teamColor()).thenComparing(by);
        if (order == Order.TAGGED) by = Comparator.<LobbyRow, Boolean>comparing(r -> !tagged(r.stats())).thenComparing(by);
        return rows.stream().sorted(by).toList();
    }

    public static Summary summary(List<LobbyRow> rows, Playing now) {
        int players = 0, known = 0, tagged = 0, nicked = 0;
        double ratio = 0, experience = 0;
        for (LobbyRow r : rows) {
            if (r.self()) continue;
            ++players;
            if (tagged(r.stats())) ++tagged;
            if (r.stats().state() == PlayerStats.State.NICKED) ++nicked;
            if (r.stats().state() != PlayerStats.State.OK) continue;
            ++known;
            ratio += r.stats().ratio(now);
            experience += r.stats().experience(now);
        }
        return new Summary(players, known, tagged, nicked, known > 0 ? ratio / known : 0, known > 0 ? experience / known : 0);
    }

    /** Strongest first, teams that are out last. None in SkyWars, or when everyone is alone and no beds are shown. */
    public static List<Team> teams(List<LobbyRow> rows, Playing now, List<Sidebar.Team> beds) {
        if (now.mode() == GameMode.SKYWARS) return List.of();
        Map<Character, List<LobbyRow>> byColor = new LinkedHashMap<>();
        rows.stream().filter(r -> r.teamColor() != 0).forEach(r -> byColor.computeIfAbsent(r.teamColor(), k -> new ArrayList<>()).add(r));
        boolean alone = byColor.values().stream().noneMatch(members -> members.size() > 1);
        if (byColor.isEmpty() || (alone && beds.isEmpty())) return List.of();
        boolean loading = rows.stream().anyMatch(r -> r.teamColor() != 0 && r.stats().state() == PlayerStats.State.PENDING);
        List<Team> teams = new ArrayList<>(byColor.values().stream().map(members -> team(members, now, beds)).toList());
        teams.sort(Comparator.comparing(Team::out).thenComparing(Comparator.comparingDouble(Team::strength).reversed())
                .thenComparing(Comparator.comparingDouble(Team::ratio).reversed()));
        boolean clear = !loading && teams.size() > 1 && !teams.get(1).out() && teams.get(0).strength() > teams.get(1).strength();
        if (clear) teams.set(0, marked(teams.get(0), teams.get(0).known(), true));
        // Alone, the averages are just the players.
        return alone ? teams.stream().map(t -> marked(t, 0, t.strongest())).toList() : List.copyOf(teams);
    }

    private static Team marked(Team t, int known, boolean strongest) {
        return new Team(t.color(), t.letter(), t.players(), known, t.ratio(), t.experience(), t.strength(), t.self(), t.live(),
                t.bed(), t.left(), strongest);
    }

    private static Team team(List<LobbyRow> members, Playing now, List<Sidebar.Team> beds) {
        int known = 0;
        double ratio = 0, experience = 0, strength = 0;
        for (LobbyRow r : members) {
            if (r.stats().state() != PlayerStats.State.OK) continue;
            double q = r.stats().ratio(now), e = r.stats().experience(now);
            ++known;
            ratio += q;
            experience += e;
            strength += q * q * e;
        }
        int n = Math.max(known, 1);
        char letter = members.get(0).teamLetter();
        var bed = beds.stream().filter(b -> b.letter() != 0 && b.letter() == letter).findFirst();
        return new Team(members.get(0).teamColor(), letter, members.size(), known, ratio / n, experience / n, strength / n,
                members.stream().anyMatch(LobbyRow::self), bed.isPresent(), bed.map(Sidebar.Team::bed).orElse(false),
                bed.map(Sidebar.Team::left).orElse(0), false);
    }
}
