package dev.gooseify.client.hypixel;

import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.HudStyle;
import dev.gooseify.client.setting.Picks;
import dev.gooseify.core.Settings;
import dev.gooseify.core.game.LobbyRow;
import dev.gooseify.core.stats.BedwarsRecord;
import dev.gooseify.core.stats.Duels;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.GameRecord;
import dev.gooseify.core.stats.PlayerStats;
import dev.gooseify.core.stats.Playing;
import dev.gooseify.core.stats.Tag;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static dev.gooseify.core.stats.GameMode.BEDWARS;
import static dev.gooseify.core.stats.GameMode.DUELS;
import static dev.gooseify.core.stats.GameMode.SKYWARS;

/** What the player table and Gooseify's player list can show about someone. */
enum Column {
    SEEN("Seen", "Games you've played together before"),
    STARS("Stars", "Level", BEDWARS, SKYWARS),
    TITLE("Title", "Title for this duel, from its wins", DUELS),
    FKDR("FKDR", "Final kills to final deaths", BEDWARS),
    MFKDR("MFKDR", "This month's FKDR, with an Urchin key", BEDWARS),
    KDR("KDR", "Kills to deaths", SKYWARS, DUELS),
    WLR("WLR", "Wins to losses"),
    BBLR("BBLR", "Beds broken to beds lost", BEDWARS),
    FINALS("Finals", "Final kills", BEDWARS),
    KILLS("Kills", "Kills", SKYWARS, DUELS),
    WINS("Wins", "Wins"),
    BEDS("Beds", "Beds broken", BEDWARS),
    WS("WS", "Winstreak", BEDWARS, DUELS),
    BEST("Best WS", "Best winstreak", DUELS),
    PING("Ping", "Average ping, with a Bordic key"),
    TAGS("Tags", "From tag services, and your own notes");

    final String header, about;
    private final Set<GameMode> modes;

    Column(String header, String about, GameMode... modes) {
        this.header = header;
        this.about = about;
        this.modes = modes.length == 0 ? EnumSet.allOf(GameMode.class) : EnumSet.copyOf(Arrays.asList(modes));
    }

    String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    static Column byId(String id) {
        return valueOf(id.toUpperCase(Locale.ROOT));
    }

    static List<Picks.Option> options(GameMode mode) {
        return Arrays.stream(values()).filter(c -> c.modes.contains(mode)).map(c -> new Picks.Option(c.id(), c.header, c.about)).toList();
    }

    boolean right() {
        return this != TAGS && this != TITLE;
    }

    /** False while nothing could fill it in. */
    boolean usable(Settings settings) {
        return switch (this) {
            case MFKDR -> !settings.urchinKey().isEmpty() && settings.urchinMonthly();
            case PING -> settings.bordicWinstreak();
            default -> true;
        };
    }

    /** Null for an empty cell. */
    Runs cell(LobbyRow row, Playing now, Settings settings, HudStyle style) {
        PlayerStats s = row.stats();
        int text = style.text.argb(), soft = style.label.argb();
        if (this == SEEN) return row.timesBefore() <= 0 ? null : Runs.of(row.timesBefore() + "x", row.timesBefore() >= 3 ? Theme.CAUTION : soft);
        if (this == TAGS) return tags(s);
        if (s.state() == PlayerStats.State.PENDING && s.requested()) return new Runs().bar();
        if (s.state() != PlayerStats.State.OK) return null;
        BedwarsRecord bed = s.bed(now);
        GameRecord game = now.mode() == SKYWARS ? s.sky().all() : s.duels().of(now.duel());
        boolean bedwars = now.mode() == BEDWARS;
        return switch (this) {
            case STARS -> Runs.of(s.levelText(now.mode()), text);
            case TITLE -> {
                var title = Duels.title(now.duel(), game.wins());
                yield title.text().isEmpty() ? unknown() : Runs.of(title.text(), Theme.mc(Character.digit(title.color(), 16)));
            }
            case FKDR -> ratio(bed.fkdr(), settings.fkdrSteps());
            case MFKDR -> s.hasMonthly() && s.extras().monthlyFinals() + s.extras().monthlyFinalDeaths() > 0 ? ratio(s.mfkdr(), settings.fkdrSteps()) : unknown();
            case KDR -> now.mode() == SKYWARS ? ratio(game.kdr(), settings.kdrSteps()) : Runs.of(fixed(game.kdr()), text);
            case WLR -> now.mode() == DUELS ? ratio(game.wlr(), settings.wlrSteps()) : Runs.of(fixed(bedwars ? bed.wlr() : game.wlr()), text);
            case BBLR -> Runs.of(fixed(bed.bblr()), text);
            case FINALS -> number(bed.finals(), text);
            case KILLS -> number(game.kills(), text);
            case WINS -> number(bedwars ? bed.wins() : game.wins(), text);
            case BEDS -> number(bed.beds(), text);
            case WS -> {
                int streak = bedwars ? bed.winstreak() : game.winstreak();
                yield streak < 0 ? hidden() : Runs.of((bedwars && s.extras().winstreakApprox() ? "~" : "") + streak, text);
            }
            case BEST -> game.bestWinstreak() < 0 ? hidden() : number(game.bestWinstreak(), text);
            case PING -> s.extras().pingAvg() > 0 ? ping(s.extras().pingAvg()) : row.ping() > 1 ? ping(row.ping()) : unknown();
            case SEEN, TAGS -> null;
        };
    }

    /** A row of a table. Someone without figures has the reason where those would start. */
    static Runs[] cells(List<Column> columns, LobbyRow row, Playing now, Settings settings, HudStyle style) {
        Runs[] cells = new Runs[columns.size()];
        for (int i = 0; i < cells.length; i++) cells[i] = columns.get(i).cell(row, now, settings, style);
        int first = !columns.isEmpty() && columns.getFirst() == SEEN ? 1 : 0;
        if (first == cells.length) return cells;
        PlayerStats s = row.stats();
        if (s.state() == PlayerStats.State.NICKED) cells[first] = new Runs().add("Nick", Theme.BAD, 0, Runs.Mark.BADGE).loose();
        else if (s.state() == PlayerStats.State.ERROR) {
            String error = s.error().isEmpty() ? "Lookup failed" : Character.toUpperCase(s.error().charAt(0)) + s.error().substring(1);
            cells[first] = Runs.of(error, style.label.argb()).loose();
        }
        return cells;
    }

    private static Runs tags(PlayerStats s) {
        Runs runs = new Runs();
        for (Tag tag : s.tags()) runs.add(tag.shortText() + (tag.verified() ? "" : "?"), 0xFF000000 | tag.color(), runs.isEmpty() ? 0 : 5);
        // Not every service has answered, so an empty cell would say more than is known.
        if (runs.isEmpty() && s.state() == PlayerStats.State.OK && s.tagState().failed() != 0) runs.add("?", Theme.DISABLED);
        return runs.isEmpty() ? null : runs;
    }

    static Runs ratio(double value, Settings.Steps steps) {
        return Runs.of(fixed(value), colour(value, steps));
    }

    static int colour(double v, Settings.Steps s) {
        return Theme.THREAT[v < s.grey() ? 0 : v < s.white() ? 1 : v < s.yellow() ? 2 : v < s.gold() ? 3 : 4];
    }

    static int colour(double v, Playing now, Settings settings) {
        return colour(v, now.mode() == SKYWARS ? settings.kdrSteps() : now.mode() == DUELS ? settings.wlrSteps() : settings.fkdrSteps());
    }

    static String fixed(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static Runs number(int value, int colour) {
        return Runs.of(String.format(Locale.ROOT, "%,d", value), colour);
    }

    static Runs ping(int ms) {
        return Runs.of(ms + " ms", ms < 80 ? Theme.GOOD : ms < 150 ? Theme.THREAT[2] : Theme.BAD);
    }

    private static Runs unknown() {
        return Runs.of("-", Theme.DISABLED);
    }

    private static Runs hidden() {
        return Runs.of("?", Theme.DISABLED);
    }
}
