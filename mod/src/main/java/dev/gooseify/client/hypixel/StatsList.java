package dev.gooseify.client.hypixel;

import dev.gooseify.client.config.Config;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.Hud;
import dev.gooseify.client.hud.HudStyle;
import dev.gooseify.client.mixin.pvp.PlayerTabOverlayAccessor;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.setting.Picks;
import dev.gooseify.core.Settings;
import dev.gooseify.core.game.LobbyRow;
import dev.gooseify.core.parse.Place;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.PlayerStats;
import dev.gooseify.core.stats.Playing;
import dev.gooseify.core.stats.Tag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.overlay.PlayerTabOverlay;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.client.resource.skin.DefaultSkinUtils;
import net.minecraft.resource.Identifier;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.criterion.ScoreboardCriterion;
import net.minecraft.text.Text;
import net.minecraft.world.WorldSettings;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The player list as a table, as the overlay has it: faces, names, a column for each stat, and what the tags mean
 * underneath. It works on any server; without stats it shows names, scores and pings.
 */
public final class StatsList {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final float TOP = 8, PAD = 12, ROW = 20, FACE = 16, LINE = 18, GAP = 14, BETWEEN = 28, NAME = FACE + 8;
    private static final int MOST_TABLES = 4;
    /** Stats arrive while it's open, but working it out afresh for a hundred players every frame would cost frames. */
    private static final long FRESH_MS = 100;

    private record Row(Identifier skin, Runs name, Runs[] cells, int stripe, float alpha) {
    }

    /** One column that's shown: its heading and which cell of a row it is. */
    private record Shown(String header, int cell, boolean right, boolean tags) {
    }

    private static final class Built {
        List<String> header = List.of(), footer = List.of();
        String problem;
        List<Row> rows = List.of();
        List<Shown> columns = List.of();
        List<Runs> legend = List.of();
        int tables = 1, perTable, more;
        float nameWidth, tableWidth, width, height;
        float[] widths;
    }

    private static Built built;
    private static long builtAt;
    private static int changes;
    private static float screenW, screenH, scale;

    private StatsList() {
    }

    /** The columns it can have in a mode, as the overlay starts them out. */
    public static Picks columns(GameMode mode) {
        return new Picks("columns-" + mode.id(), mode.title(), Column.options(mode), switch (mode) {
            case BEDWARS -> List.of("stars", "fkdr", "mfkdr", "wlr", "ws", "ping", "tags");
            case SKYWARS -> List.of("stars", "kdr", "wlr", "wins", "ping", "tags");
            case DUELS -> List.of("title", "wins", "wlr", "best", "ping", "tags");
        });
    }

    /** score: what the server shows beside names, or null. */
    public static void draw(PlayerTabOverlay overlay, ScoreboardObjective score, float size, boolean header, boolean footer, Map<GameMode, Picks> columns) {
        Canvas c = Canvas.get();
        c.begin();
        float s = Hud.baseScale() * size;
        c.push(0, 0, s, 1);
        HudStyle style = Modules.GENERAL.hudStyle;
        float w = c.width() / s, h = c.height() / s;
        long now = System.currentTimeMillis();
        if (built == null || now - builtAt >= FRESH_MS || now < builtAt || changes != Config.changes() || w != screenW || h != screenH || c.scale() != scale) {
            screenW = w;
            screenH = h;
            scale = c.scale();
            changes = Config.changes();
            built = build(c, style, (PlayerTabOverlayAccessor) overlay, overlay, score, header, footer, columns);
            builtAt = now;
        }
        draw(c, style, built);
        c.pop();
        c.end();
    }

    // --- Working it out ---

    private static Built build(Canvas c, HudStyle style, PlayerTabOverlayAccessor texts, PlayerTabOverlay overlay, ScoreboardObjective score,
                               boolean header, boolean footer, Map<GameMode, Picks> picked) {
        Built b = new Built();
        boolean stats = StatsEngine.running();
        Playing playing = stats ? StatsEngine.snapshot().playing() : Playing.OVERALL;
        if (header) b.header = lines(texts.gooseify$getHeader());
        if (footer) b.footer = lines(texts.gooseify$getFooter());
        if (stats && StatsEngine.snapshot().keyRefused()) b.problem = "Hypixel refused your API key. Change it in the menu, under Stats";
        else if (stats && StatsEngine.snapshot().keyMissing()) b.problem = "Add your Hypixel API key in the menu, under Stats";

        List<Column> columns = !stats ? List.of(Column.PING) : picked.get(playing.mode()).get().stream().map(Column::byId)
                .filter(column -> column == Column.PING || column.usable(StatsEngine.settings())).toList();
        List<LobbyRow> known = new ArrayList<>();
        b.rows = rows(overlay, score, stats, playing, columns, style, known);
        boolean lookedUp = known.stream().anyMatch(r -> r.stats().requested() || r.stats().state() != PlayerStats.State.PENDING);

        List<Shown> shown = new ArrayList<>();
        if (score != null) shown.add(new Shown(heading(score), 0, true, false));
        for (int i = 0; i < columns.size(); i++) {
            Column column = columns.get(i);
            int cell = i + 1;
            // Such as every stat in a hub, where nobody is looked up. Tags keep their place while they're on their way.
            boolean empty = b.rows.stream().allMatch(r -> r.cells[cell] == null);
            if (!empty || column == Column.TAGS && lookedUp) shown.add(new Shown(column.header, cell, column.right(), column == Column.TAGS));
        }
        measure(c, style, b, shown);
        b.legend = b.columns.stream().anyMatch(Shown::tags) ? legend(known, style) : List.of();
        size(c, style, b);
        return b;
    }

    private static List<String> lines(Text text) {
        if (text == null) return List.of();
        List<String> lines = new ArrayList<>();
        String style = "";  // carries on from line to line
        for (String line : text.getFormattedString().split("\n")) {
            lines.add(style + line);
            style = TextRenderer.isolateFormatting(style + line);
        }
        while (!lines.isEmpty() && blank(lines.getLast())) lines.removeLast();
        while (!lines.isEmpty() && blank(lines.getFirst())) lines.removeFirst();
        return lines;
    }

    private static boolean blank(String line) {
        return line.replaceAll("\u00a7.", "").isBlank();
    }

    private static String heading(ScoreboardObjective score) {
        String name = score.getDisplayName().replaceAll("\u00a7.", "").strip();
        boolean health = score.getRenderType() == ScoreboardCriterion.RenderType.HEARTS || name.toLowerCase(java.util.Locale.ROOT).contains("health")
                || name.contains("\u2764");
        return health ? "HP" : name.length() > 12 || name.isEmpty() ? "Score" : name;
    }

    private static List<Row> rows(PlayerTabOverlay overlay, ScoreboardObjective score, boolean stats, Playing playing, List<Column> columns,
                                  HudStyle style, List<LobbyRow> known) {
        List<Row> rows = new ArrayList<>();
        List<Character> teams = new ArrayList<>();
        Set<String> listed = new HashSet<>();
        Settings settings = StatsEngine.settings();
        String self = MC.getSession().getUsername();
        for (PlayerInfo info : PlayerTabOverlayAccessor.gooseify$ordering().sortedCopy(MC.getNetworkHandler().getOnlinePlayers())) {
            String name = info.getProfile().getName();
            if (name == null) continue;
            listed.add(name);
            LobbyRow row = stats ? StatsEngine.core().row(name) : null;
            boolean mine = name.equals(self), spectating = info.getGameMode() == WorldSettings.GameMode.SPECTATOR;
            Runs[] cells = cells(columns, row, playing, settings, style, info.getPing());
            if (score != null && !spectating) {
                cells[0] = Runs.of(Integer.toString(score.getScoreboard().getScore(name, score).get()), Theme.mc(14));
            }
            rows.add(new Row(info.getSkinTexture(), marks(new Runs().add(overlay.getDisplayName(info), style.text.argb(), 0, mine ? Runs.Mark.STRONG : Runs.Mark.NONE), row),
                    cells, stripe(row), spectating || row != null && row.respawnIn() > 0 ? 0.5f : 1));
            teams.add(row == null ? 0 : row.teamLetter());
            if (row != null) known.add(row);
        }
        // Before a game Hypixel hides the names in the list, but not those of players who talk. So they go on top.
        if (stats && StatsEngine.snapshot().place() == Place.PREGAME) {
            int at = 0;
            for (LobbyRow row : StatsEngine.snapshot().players()) {
                if (listed.contains(row.name())) continue;
                Runs name = new Runs().add(row.name(), style.text.argb(), 0, Runs.Mark.NONE);
                rows.add(at, new Row(DefaultSkinUtils.getDefaultSkin(), marks(name, row), cells(columns, row, playing, settings, style, 0), 0, 1));
                teams.add(at++, (char) 0);
                known.add(row);
            }
        }
        // The game takes dead players off the list. Those about to respawn go back, after their teammates.
        if (stats && StatsEngine.inBedWars()) {
            for (LobbyRow row : StatsEngine.snapshot().players()) {
                if (row.respawnIn() <= 0 || row.out() || row.teamLetter() == 0 || listed.contains(row.name())) continue;
                String colour = "\u00a7" + row.teamColor();
                Runs name = new Runs().add(colour + row.teamLetter() + " " + row.name(), style.text.argb(), 0, row.self() ? Runs.Mark.STRONG : Runs.Mark.NONE);
                int mate = teams.lastIndexOf(row.teamLetter()), at = mate < 0 ? rows.size() : mate + 1;
                rows.add(at, new Row(DefaultSkinUtils.getDefaultSkin(), marks(name, row), cells(columns, row, playing, settings, style, 0), stripe(row), 0.5f));
                teams.add(at, row.teamLetter());
                known.add(row);
            }
        }
        return rows;
    }

    private static Runs marks(Runs name, LobbyRow row) {
        if (row == null) return name;
        if (row.inParty()) name.add(String.valueOf(Icons.USERS), Theme.PARTY, 6);
        if (row.respawnIn() > 0 && !row.out()) name.add(row.respawnIn() + "s", Theme.THREAT[2], 6);
        return name;
    }

    private static int stripe(LobbyRow row) {
        return row == null || row.teamLetter() == 0 ? 0 : PlayerTable.colour(row.teamColor());
    }

    /** The first is for the server's own score. ping: what the server says, 1 on Hypixel for not saying. */
    private static Runs[] cells(List<Column> columns, LobbyRow row, Playing playing, Settings settings, HudStyle style, int ping) {
        Runs[] cells = new Runs[columns.size() + 1];
        if (row != null) System.arraycopy(Column.cells(columns, row, playing, settings, style), 0, cells, 1, columns.size());
        int at = columns.indexOf(Column.PING) + 1;
        if (at == 0) return cells;
        boolean measured = row != null && row.stats().state() == PlayerStats.State.OK && row.stats().extras().pingAvg() > 0;
        boolean reason = at == (columns.getFirst() == Column.SEEN ? 2 : 1) && row != null && (row.stats().state() == PlayerStats.State.NICKED || row.stats().state() == PlayerStats.State.ERROR);
        if (!measured && !reason) cells[at] = ping > 1 ? Column.ping(ping) : null;
        return cells;
    }

    /** Widths, and how many tables side by side it takes for everyone to fit. Columns that don't fit go, from the end, tags last. */
    private static void measure(Canvas c, HudStyle style, Built b, List<Shown> columns) {
        int above = b.header.size() + (b.problem == null ? 0 : 1), below = b.footer.size() + (columns.stream().anyMatch(Shown::tags) ? 2 : 0) + 1;
        float room = screenH - TOP * 2 - PAD * 2 - (above + below) * LINE - ROW - 16;
        int fit = Math.max(1, (int) (room / ROW)), players = b.rows.size();
        b.nameWidth = c.width("Player", Runs.SIZE, style.weight());
        for (Row row : b.rows) b.nameWidth = Math.max(b.nameWidth, row.name.width(c, style));
        b.tables = Math.clamp((players + fit - 1) / fit, 1, MOST_TABLES);
        while (b.tables > 1 && (NAME + b.nameWidth) * b.tables + BETWEEN * (b.tables - 1) > screenW - TOP * 2 - PAD * 2) b.tables--;
        b.perTable = Math.min(fit, (players + b.tables - 1) / b.tables);
        b.more = Math.max(0, players - b.tables * b.perTable);

        List<Shown> left = new ArrayList<>(columns);
        List<Float> widths = new ArrayList<>();
        for (Shown column : left) {
            float w = c.width(column.header, Runs.SIZE, style.weight());
            for (Row row : b.rows) {
                Runs cell = row.cells[column.cell];
                if (cell != null && !cell.loose) w = Math.max(w, cell.width(c, style));
            }
            widths.add(w);
        }
        float most = (screenW - TOP * 2 - PAD * 2 - BETWEEN * (b.tables - 1)) / b.tables;
        while (!left.isEmpty() && total(b, widths) > most) {
            int last = left.size() - 1;
            if (left.get(last).tags && last > 0) last--;
            left.remove(last);
            widths.remove(last);
        }
        b.columns = left;
        b.widths = new float[widths.size()];
        for (int i = 0; i < b.widths.length; i++) b.widths[i] = widths.get(i);
        b.tableWidth = total(b, widths);
    }

    private static float total(Built b, List<Float> widths) {
        float total = NAME + b.nameWidth;
        for (float w : widths) total += GAP + w;
        return total;
    }

    private static List<Runs> legend(List<LobbyRow> players, HudStyle style) {
        record Entry(String badge, String text, int colour) {
        }
        Set<Entry> entries = new HashSet<>();
        boolean unverified = false;
        for (LobbyRow row : players) {
            for (Tag tag : row.stats().tags()) {
                if (tag.source().equals("You")) continue;  // your own say what they mean
                unverified |= !tag.verified();
                String text = tag.legendText().isEmpty() ? tag.label() : tag.legendText();
                int more = text.indexOf(" (");
                if (more >= 0) text = text.substring(0, more);
                entries.add(new Entry(tag.legendBadge().isEmpty() ? tag.shortText() : tag.legendBadge(), tag.source() + ": " + text, 0xFF000000 | tag.color()));
            }
        }
        List<Runs> legend = new ArrayList<>();
        entries.stream().sorted(Comparator.comparing(Entry::text).thenComparing(Entry::badge))
                .forEach(e -> legend.add(Runs.of(e.badge, e.colour).add(e.text, style.label.argb(), 5)));
        if (unverified) legend.add(Runs.of("?", Theme.MUTED).add("Not verified", style.label.argb(), 5));
        return legend;
    }

    private static void size(Canvas c, HudStyle style, Built b) {
        float inner = b.tableWidth * b.tables + BETWEEN * (b.tables - 1), most = screenW - TOP * 2 - PAD * 2;
        for (String line : b.header) inner = Math.max(inner, c.width(line, Runs.SIZE, style.weight()));
        for (String line : b.footer) inner = Math.max(inner, c.width(line, Runs.SIZE, style.weight()));
        if (b.problem != null) inner = Math.max(inner, c.width(b.problem, Runs.SIZE, style.weight()));
        inner = Math.min(inner, most);
        b.width = inner + PAD * 2;
        b.legend = wrap(c, style, b.legend, inner);
        // What the tags mean can take more lines than were kept for it. The players matter more.
        while (b.legend.size() > 2 && height(b) > screenH - TOP * 2) b.legend.removeLast();
        b.height = height(b);
    }

    private static float height(Built b) {
        int lines = b.header.size() + (b.problem == null ? 0 : 1) + (b.more > 0 ? 1 : 0) + b.legend.size() + b.footer.size();
        return PAD * 2 + lines * LINE + ROW * (1 + b.perTable) + (b.header.isEmpty() ? 0 : 4) + (b.legend.isEmpty() ? 0 : 6) + (b.footer.isEmpty() ? 0 : 6);
    }

    /** As many entries to a line as fit. */
    private static List<Runs> wrap(Canvas c, HudStyle style, List<Runs> entries, float width) {
        List<Runs> lines = new ArrayList<>();
        for (Runs entry : entries) {
            if (!lines.isEmpty() && lines.getLast().width(c, style) + 18 + entry.width(c, style) <= width) lines.getLast().add(entry, 18);
            else lines.add(entry);
        }
        return lines;
    }

    // --- Drawing it ---

    private static void draw(Canvas c, HudStyle style, Built b) {
        c.push((screenW - b.width) / 2, TOP, 1, 1);
        // Solid enough to read over the HUDs under it, however light the player likes those.
        int background = style.background.argb();
        c.rect(0, 0, b.width, b.height, style.radius.asFloat(), background | 0xF0000000);
        if (style.outline.on()) c.border(0, 0, b.width, b.height, style.radius.asFloat(), 1, style.outlineColour.argb());
        float y = PAD + LINE / 2 - 2;
        for (String line : b.header) y = centred(c, style, line, b.width, y, style.text.argb());
        if (!b.header.isEmpty()) y += 4;
        if (b.problem != null) y = centred(c, style, b.problem, b.width, y, Theme.CAUTION);
        y += 2 - LINE / 2;
        float x = (b.width - b.tableWidth * b.tables - BETWEEN * (b.tables - 1)) / 2;
        for (int table = 0; table < b.tables; table++) {
            int from = table * b.perTable, to = Math.min(b.rows.size(), from + b.perTable);
            if (from < to) table(c, style, b, b.rows.subList(from, to), x + table * (b.tableWidth + BETWEEN), y);
        }
        y += ROW * (1 + b.perTable) + LINE / 2;
        if (b.more > 0) y = centred(c, style, "and " + b.more + " more", b.width, y, style.label.argb());
        if (!b.legend.isEmpty()) y += 6;
        for (Runs line : b.legend) {
            line.draw(c, style, (b.width - line.width(c, style)) / 2, y);
            y += LINE;
        }
        if (!b.footer.isEmpty()) y += 6;
        for (String line : b.footer) y = centred(c, style, line, b.width, y, style.text.argb());
        c.pop();
    }

    private static float centred(Canvas c, HudStyle style, String line, float width, float y, int colour) {
        Weight weight = style.weight();
        String fits = c.fit(line, width - PAD * 2 + 1, Runs.SIZE, weight);
        style.write(c, fits, (width - c.width(fits, Runs.SIZE, weight)) / 2, y, Runs.SIZE, colour);
        return y + LINE;
    }

    private static void table(Canvas c, HudStyle style, Built b, List<Row> rows, float left, float y) {
        float mid = y + ROW / 2, x = left + NAME + b.nameWidth + GAP;
        style.write(c, "Player", left + NAME, mid, Runs.SIZE, style.label.argb());
        for (int i = 0; i < b.widths.length; i++) {
            Shown column = b.columns.get(i);
            style.write(c, column.header, column.right ? x + b.widths[i] - c.width(column.header, Runs.SIZE, style.weight()) : x, mid, Runs.SIZE, style.label.argb());
            x += b.widths[i] + GAP;
        }
        for (int r = 0; r < rows.size(); r++) {
            Row row = rows.get(r);
            y += ROW;
            mid = y + ROW / 2;
            if (r % 2 == 1) c.rect(left - 4, y, b.tableWidth + 8, ROW, 3, Theme.ROW_STRIPE);
            c.push(0, 0, 1, row.alpha);
            if (row.stripe != 0) c.rect(left - 9, mid - 7, 3, 14, 1.5f, row.stripe);
            c.face(row.skin, left, mid - FACE / 2, FACE, 3);
            row.name.draw(c, style, left + NAME, mid);
            x = left + NAME + b.nameWidth + GAP;
            for (int i = 0; i < b.widths.length; i++) {
                Runs cell = row.cells[b.columns.get(i).cell];
                if (cell != null) cell.draw(c, style, b.columns.get(i).right && !cell.loose ? x + b.widths[i] - cell.width(c, style) : x, mid);
                x += b.widths[i] + GAP;
            }
            c.pop();
        }
    }
}
