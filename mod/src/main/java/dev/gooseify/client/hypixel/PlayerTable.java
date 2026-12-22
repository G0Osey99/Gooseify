package dev.gooseify.client.hypixel;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.hud.Spots;
import dev.gooseify.client.setting.Choice;
import dev.gooseify.client.setting.Key;
import dev.gooseify.client.setting.Picks;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.core.Settings;
import dev.gooseify.core.game.LobbyRow;
import dev.gooseify.core.game.PartyJoin;
import dev.gooseify.core.game.Rows;
import dev.gooseify.core.game.Snapshot;
import dev.gooseify.core.game.SteadyOrder;
import dev.gooseify.core.stats.Bedwars;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.PlayerStats;
import dev.gooseify.core.stats.Playing;

import java.util.List;

/** Everyone in your lobby with their stats, grouped by team. */
final class PlayerTable extends PanelHud {
    private enum Show {
        ALWAYS("Always"), LOBBY("Before a game"), TAB("With the player list");

        private final String label;

        Show(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private enum Order {
        TEAM(Rows.Order.TEAM), RATIO(Rows.Order.RATIO), STARS(Rows.Order.EXPERIENCE), TAGGED(Rows.Order.TAGGED);

        private final Rows.Order order;

        Order(Rows.Order order) {
            this.order = order;
        }

        @Override
        public String toString() {
            return name().charAt(0) + name().substring(1).toLowerCase(java.util.Locale.ROOT);
        }
    }

    private static final float TEAM_LINE = 400;

    private final Choice<Show> show = choice("show", "Show it", Show.ALWAYS);
    private final Slider hideAfter = slider("hide-after", "Hide it this far into a game", 20, 0, 120, 5).unit(" s").when(() -> show.is(Show.LOBBY));
    private final Key key = key("key", "Show or hide it", Key.NONE).about("Until the next game");
    private final Choice<Order> order = choice("order", "Order", Order.TEAM);
    private final Toggle averages = toggle("averages", "Lobby average", true);
    private final Toggle teams = toggle("teams", "Teams", true).about("Each team's average and whether its bed stands, strongest first");
    private final Toggle compact = toggle("compact", "Smaller rows", false);
    private final Picks bedwars = add(new Picks("bedwars-columns", "Bed Wars", Column.options(GameMode.BEDWARS),
            List.of("seen", "stars", "fkdr", "mfkdr", "wlr", "finals", "wins", "ws", "tags")).group("Columns"));
    private final Picks skywars = add(new Picks("skywars-columns", "SkyWars", Column.options(GameMode.SKYWARS),
            List.of("seen", "stars", "kdr", "wlr", "kills", "wins", "tags")).group("Columns"));
    private final Picks duels = add(new Picks("duels-columns", "Duels", Column.options(GameMode.DUELS),
            List.of("seen", "title", "wlr", "kdr", "wins", "ws", "best", "tags")).group("Columns"));

    private final SteadyOrder steady = new SteadyOrder();
    private boolean inGame;
    private long gameSince;
    private Boolean override;

    PlayerTable() {
        super("player-table", "Player table", "Your lobby, by team", Icons.TABLE_2, true, Spots.playerTable());
        keywords("overlay lobby fkdr stars who");
        styled();
    }

    @Override
    protected boolean wanted() {
        boolean game = StatsEngine.snapshot().place() == dev.gooseify.core.parse.Place.GAME;
        if (game != inGame) {
            inGame = game;
            gameSince = System.currentTimeMillis();
            override = null;
        }
        return override != null ? override : byItself();
    }

    private boolean byItself() {
        return switch (show.get()) {
            case ALWAYS -> true;
            case LOBBY -> !inGame || System.currentTimeMillis() - gameSince < hideAfter.get() * 1000;
            case TAB -> mc.options.playerListKey.isPressed();
        };
    }

    @Override
    public void keyPressed(int code) {
        if (key.matches(code) && StatsEngine.running()) override = !wanted();
    }

    private Picks columns(GameMode mode) {
        return switch (mode) {
            case BEDWARS -> bedwars;
            case SKYWARS -> skywars;
            case DUELS -> duels;
        };
    }

    @Override
    protected boolean build(Panel panel, Snapshot now, boolean sample) {
        List<LobbyRow> rows = now.players();
        if (rows.isEmpty() && now.parties().isEmpty()) return false;
        Playing playing = now.playing();
        Settings settings = StatsEngine.settings();
        int text = style().text.argb(), soft = style().label.argb();
        panel.header(Icons.SWORDS, playing.title(), rows.isEmpty() ? "" : rows.size() == 1 ? "1 player" : rows.size() + " players");
        if (now.keyRefused()) panel.line().add("Hypixel refused your API key. Change it in the menu, under Stats", Theme.BAD);
        else if (now.keyMissing()) panel.line().add("Add your Hypixel API key in the menu, under Stats", Theme.CAUTION);
        if (rows.isEmpty()) panel.line().add("Players fill in when the game starts", soft);
        if (averages.on()) average(panel, now, settings, text, soft);
        if (!now.parties().isEmpty()) parties(panel, now.parties());
        if (teams.on()) teams(panel, now, settings, soft);
        if (!rows.isEmpty()) table(panel, rows, playing, settings, text, soft, sample);
        return true;
    }

    private static void average(Panel panel, Snapshot now, Settings settings, int text, int soft) {
        Rows.Summary lobby = now.summary();
        if (lobby.known() == 0 && lobby.tagged() == 0 && lobby.nicked() == 0) return;
        Runs line = panel.line();
        if (lobby.known() > 0) {
            GameMode mode = now.playing().mode();
            line.add("Average", soft);
            int level = (int) Math.round(lobby.experience());
            if (mode == GameMode.BEDWARS) line.add(Bedwars.levelText(level), text, 10);
            else line.add(String.valueOf(level), text, 10).add(mode == GameMode.DUELS ? "wins" : "stars", soft, 5);
            line.add(Column.fixed(lobby.ratio()), Column.colour(lobby.ratio(), now.playing(), settings), 10).add(mode.ratioName(), soft, 5);
        }
        if (lobby.tagged() > 0) line.add(lobby.tagged() + " tagged", Theme.BAD, line.isEmpty() ? 0 : 12);
        if (lobby.nicked() > 0) line.add(lobby.nicked() + " nicked", Theme.CAUTION, line.isEmpty() ? 0 : 12);
    }

    private static void parties(Panel panel, List<PartyJoin> parties) {
        StringBuilder line = new StringBuilder("Parties");
        for (PartyJoin party : parties) {
            line.append("  ").append(party.size()).append(party.size() == 2 ? "?" : "").append(party.includesYou() ? " (you)" : "");
        }
        panel.line().add(line.toString(), Theme.PARTY);
    }

    private static void teams(Panel panel, Snapshot now, Settings settings, int soft) {
        if (now.teams().isEmpty()) return;
        Runs line = panel.line().add("Teams", soft);
        float used = 40;
        for (Rows.Team team : now.teams()) {
            float fade = team.out() ? 0.45f : 1;
            if (used > TEAM_LINE) {
                line = panel.line();
                used = 0;
            }
            float gap = used == 0 ? 0 : 12;
            if (team.strongest()) {
                line.add(String.valueOf(Icons.TROPHY), Theme.CAUTION, gap);
                gap = 4;
                used += 18;
            }
            String name = team.letter() != 0 ? String.valueOf(team.letter()) : team.self() ? "You" : now.teams().size() == 2 ? "Them" : "?";
            line.add(name, Theme.alpha(colour(team.color()), fade), gap, team.self() ? Runs.Mark.UNDERLINE : Runs.Mark.STRONG);
            if (team.live()) {
                if (team.bed()) line.add(String.valueOf(Icons.BED), Theme.GOOD, 4);
                else if (team.out()) line.add(String.valueOf(Icons.X), Theme.alpha(Theme.BAD, fade), 4);
                else line.add(Icons.USER + "" + team.left(), Theme.THREAT[2], 4);
            }
            if (team.known() > 0) line.add(Column.fixed(team.ratio()), Theme.alpha(Column.colour(team.ratio(), now.playing(), settings), fade), 4);
            else if (!team.live()) line.add("-", Theme.DISABLED, 4);
            used += 62;
        }
    }

    static int colour(char code) {
        int index = Character.digit(code, 16);
        return index < 0 ? Theme.TEXT : Theme.mc(index);
    }

    private void table(Panel panel, List<LobbyRow> rows, Playing playing, Settings settings, int text, int soft, boolean sample) {
        boolean seen = rows.stream().anyMatch(r -> r.timesBefore() > 0);
        List<Column> columns = columns(playing.mode()).get().stream().map(Column::byId)
                .filter(c -> sample || (c == Column.SEEN ? seen : c.usable(settings))).toList();
        boolean[] right = new boolean[columns.size() + 1];
        Runs[] heads = new Runs[right.length];
        heads[0] = Runs.of("Player", soft);
        for (int i = 0; i < columns.size(); i++) {
            right[i + 1] = columns.get(i).right();
            heads[i + 1] = Runs.of(columns.get(i).header, soft);
        }
        Panel.Grid grid = panel.grid(new Panel.Grid(compact.on() ? 16 : 19, true, right));
        grid.row(heads);
        List<LobbyRow> sorted = sample ? Rows.sort(rows, order.get().order, playing) : steady.sort(rows, order.get().order, playing, System.currentTimeMillis());
        for (LobbyRow row : sorted) {
            Runs[] cells = new Runs[right.length];
            cells[0] = name(row, text);
            String state = switch (row.stats().state()) {
                case ERROR -> row.stats().error().isEmpty() ? "Lookup failed" : Character.toUpperCase(row.stats().error().charAt(0)) + row.stats().error().substring(1);
                default -> null;
            };
            for (int i = 0; i < columns.size(); i++) {
                cells[i + 1] = columns.get(i).cell(row, playing, settings, style());
                boolean first = columns.get(i) != Column.SEEN && (i == 0 || i == 1 && columns.getFirst() == Column.SEEN);
                if (first && row.stats().state() == PlayerStats.State.NICKED) cells[i + 1] = new Runs().add("Nick", Theme.BAD, 0, Runs.Mark.BADGE).loose();
                else if (first && state != null) cells[i + 1] = Runs.of(state, soft).loose();
            }
            Panel.Row shown = grid.row(cells);
            shown.stripe = row.teamColor() == 0 ? 0 : colour(row.teamColor());
            shown.alpha = row.out() || row.away() ? 0.5f : 1;
        }
    }

    private static Runs name(LobbyRow row, int text) {
        Runs name = new Runs();
        if (row.teamLetter() != 0) name.add(String.valueOf(row.teamLetter()), colour(row.teamColor()), 0, Runs.Mark.STRONG);
        name.add(row.name(), row.self() ? Theme.BRIGHT : text, name.isEmpty() ? 0 : 6, row.out() ? Runs.Mark.STRIKE : row.self() ? Runs.Mark.STRONG : Runs.Mark.NONE);
        if (row.inParty()) name.add(String.valueOf(Icons.USERS), Theme.PARTY, 6);
        if (row.respawnIn() > 0 && !row.out()) name.add(row.respawnIn() + "s", Theme.THREAT[2], 6);
        return name;
    }
}
