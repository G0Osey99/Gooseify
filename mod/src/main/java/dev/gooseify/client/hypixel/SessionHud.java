package dev.gooseify.client.hypixel;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.hud.Spots;
import dev.gooseify.client.setting.Picks;
import dev.gooseify.core.data.SessionView;
import dev.gooseify.core.game.Snapshot;
import dev.gooseify.core.stats.BedwarsRecord;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.GameRecord;
import dev.gooseify.core.stats.Playing;

import java.util.List;

/** Your numbers since you started playing, against your overall ones. */
final class SessionHud extends PanelHud {
    private final Picks rows = add(new Picks("rows", "Rows", List.of(
            new Picks.Option("fkdr", "FKDR", "Final kills to final deaths"), new Picks.Option("wlr", "WLR", "Wins to losses"),
            new Picks.Option("bblr", "BBLR", "Beds broken to beds lost"), new Picks.Option("finals", "Finals", "Final kills and final deaths"),
            new Picks.Option("wins", "Wins", "Wins and losses"), new Picks.Option("beds", "Beds", "Beds broken and lost"),
            new Picks.Option("time", "Game time", "How long your games last")),
            List.of("fkdr", "wlr", "bblr", "finals", "wins", "beds")).about("In Bed Wars. SkyWars and Duels have their own"));

    SessionHud() {
        super("session", "Session stats", "Today against your overall", Icons.TROPHY, true, Spots.sessionStats());
        keywords("today fkdr winstreak progress");
        styled();
    }

    @Override
    protected boolean build(Panel panel, Snapshot now, boolean sample) {
        SessionView view = now.session();
        int soft = style().label.argb();
        if (!view.ready()) {
            if (view.status().isEmpty() || now.keyMissing()) return false;  // the player table says so already
            panel.header(Icons.TROPHY, "Session", "");
            panel.line().add(Character.toUpperCase(view.status().charAt(0)) + view.status().substring(1), soft);
            return true;
        }
        Playing playing = now.playing();
        boolean bedwars = playing.mode() == GameMode.BEDWARS, skywars = playing.mode() == GameMode.SKYWARS;
        GameRecord game = skywars ? view.delta().sky().all() : view.delta().duels().of(playing.duel());
        GameRecord gameOverall = skywars ? view.overall().sky().all() : view.overall().duels().of(playing.duel());
        BedwarsRecord bed = view.delta().overall(), bedOverall = view.overall().overall();
        int games = bedwars ? bed.wins() + bed.losses() : game.games(), streak = bedwars ? bedOverall.winstreak() : gameOverall.winstreak();
        String detail = clock(view.seconds()) + " \u00b7 " + (games == 1 ? "1 game" : games + " games");
        if (!skywars && streak >= 0) detail += " \u00b7 WS " + streak;
        panel.header(Icons.TROPHY, bedwars ? "Session" : playing.title() + " session", detail);

        Panel.Grid grid = panel.grid(new Panel.Grid(18, true, false, false, false));
        grid.row(null, Runs.of("Session", soft), Runs.of("Overall", soft));
        if (bedwars) {
            for (String row : rows.get()) {
                switch (row) {
                    case "fkdr" -> ratio(grid, "FKDR", bed.fkdr(), bedOverall.fkdr(), bed.finals() + bed.finalDeaths() > 0);
                    case "wlr" -> ratio(grid, "WLR", bed.wlr(), bedOverall.wlr(), games > 0);
                    case "bblr" -> ratio(grid, "BBLR", bed.bblr(), bedOverall.bblr(), bed.beds() + bed.bedsLost() > 0);
                    case "finals" -> count(grid, "Finals", bed.finals(), bed.finalDeaths());
                    case "wins" -> count(grid, "Wins", bed.wins(), bed.losses());
                    case "beds" -> count(grid, "Beds", bed.beds(), bed.bedsLost());
                    default -> time(grid, view, playing);
                }
            }
        } else {
            ratio(grid, "KDR", game.kdr(), gameOverall.kdr(), game.kills() + game.deaths() > 0);
            ratio(grid, "WLR", game.wlr(), gameOverall.wlr(), games > 0);
            count(grid, "Kills", game.kills(), game.deaths());
            count(grid, "Wins", game.wins(), game.losses());
            if (rows.has("time")) time(grid, view, playing);
        }
        if (view.uncounted()) panel.line().add("Hypixel doesn't count this game", Theme.CAUTION);
        else if (!view.status().isEmpty()) panel.line().add(view.status(), Theme.CAUTION);
        return true;
    }

    private void ratio(Panel.Grid grid, String label, double session, double overall, boolean played) {
        Runs mine = played ? Runs.of(Column.fixed(session), session >= overall ? Theme.GOOD : Theme.BAD) : Runs.of("-", Theme.DISABLED);
        grid.row(Runs.of(label, style().text.argb()), mine, Runs.of(Column.fixed(overall), style().label.argb()));
    }

    private void count(Panel.Grid grid, String label, int good, int bad) {
        grid.row(Runs.of(label, style().text.argb()), Runs.of(good + " / " + bad, style().text.argb()).loose(), null);
    }

    private void time(Panel.Grid grid, SessionView view, Playing playing) {
        SessionView.GameTime time = view.time().get(playing.mode().ordinal());
        if (time.games() > 0) grid.row(Runs.of("Game time", style().text.argb()), Runs.of(clock(time.average()), style().text.argb()), Runs.of("average", style().label.argb()));
    }
}
