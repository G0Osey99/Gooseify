package dev.gooseify.client.hypixel;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.hud.Spots;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.core.game.LobbyRow;
import dev.gooseify.core.game.Snapshot;
import dev.gooseify.core.parse.Sidebar;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;

import java.util.Comparator;
import java.util.List;

/** The rest of your team in Bed Wars. Everything here is also in the game's own player list or its chat. */
final class Teammates extends PanelHud {
    private static final int UNKNOWN = -1, LOW = 6, HURT = 12;

    /** health: UNKNOWN if the list doesn't say. respawnIn: seconds, 0 if they're not waiting. */
    private record Mate(String name, char colour, int health, int respawnIn, boolean out, boolean away) {
    }

    private static final List<Mate> SAMPLE = List.of(new Mate("LilyPadLad_", 'c', UNKNOWN, 0, true, true),
            new Mate("PondPatroller", 'c', 9, 0, false, false), new Mate("SoggyBread", 'c', UNKNOWN, 3, false, true));

    private final Toggle health = toggle("health", "Health", true).about("The number beside their name in the player list");
    private List<Mate> mates = List.of();

    Teammates() {
        super("teammates", "Teammates", "Their health, and who's out", Icons.HEART_PULSE, false, Spots.teammates());
        keywords("team mates hearts hp respawn dead bed wars");
        styled();
    }

    @Override
    protected boolean wanted() {
        return StatsEngine.inBedWars();
    }

    /** Health isn't in a snapshot, so a new one doesn't come with every hit. */
    @Override
    public void tick() {
        mates = wanted() && mc.world != null ? mates(StatsEngine.snapshot()) : List.of();
    }

    @Override
    protected Object also() {
        return mates;
    }

    @Override
    protected boolean build(Panel panel, Snapshot now, boolean sample) {
        List<Mate> shown = sample ? SAMPLE : mates;
        if (shown.isEmpty()) return false;
        panel.header(Icons.HEART_PULSE, "Teammates", "");
        Panel.Grid grid = panel.grid(new Panel.Grid(18, false, false, true));
        for (Mate mate : shown) {
            Panel.Row row = grid.row(Runs.of(mate.name, PlayerTable.colour(mate.colour)), state(mate));
            if (mate.out || mate.away) row.alpha = 0.55f;
        }
        return true;
    }

    private Runs state(Mate mate) {
        if (mate.out) return Runs.of("Out", style().label.argb());
        if (mate.respawnIn > 0) return Runs.of(mate.respawnIn + "s", Theme.CAUTION);
        if (mate.health == UNKNOWN || !health.on()) return null;
        int colour = mate.health <= LOW ? Theme.BAD : mate.health <= HURT ? Theme.CAUTION : style().text.argb();
        return Runs.of(Integer.toString(mate.health), colour).add(String.valueOf(Icons.HEART), Theme.BAD, 4);
    }

    /** By name, so nobody changes places when the game takes the dead off its list. */
    private static List<Mate> mates(Snapshot now) {
        char team = team(now);
        if (team == 0) return List.of();
        Scoreboard board = mc.world.getScoreboard();
        ScoreboardObjective list = board.getDisplayObjective(0);
        return now.players().stream().filter(row -> row.teamLetter() == team && !row.self())
                .sorted(Comparator.comparing(LobbyRow::name, String.CASE_INSENSITIVE_ORDER))
                .map(row -> new Mate(row.name(), row.teamColor(), row.away() ? UNKNOWN : health(board, list, row.name()), row.respawnIn(), row.out(), row.away()))
                .toList();
    }

    /** The sidebar marks your team, which also works under a nick. */
    private static char team(Snapshot now) {
        for (Sidebar.Team team : now.beds()) if (team.yours()) return team.letter();
        for (LobbyRow row : now.players()) if (row.self()) return row.teamLetter();
        return 0;
    }

    private static int health(Scoreboard board, ScoreboardObjective list, String name) {
        // Asking for a score that isn't there would make one, of 0. The list on Tab does that, and nobody alive has 0.
        int score = list == null || !board.hasScore(name, list) ? 0 : board.getScore(name, list).get();
        return score > 0 ? score : UNKNOWN;
    }
}
