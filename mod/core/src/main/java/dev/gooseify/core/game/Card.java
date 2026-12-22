package dev.gooseify.core.game;

import dev.gooseify.core.Settings;
import dev.gooseify.core.data.Note;
import dev.gooseify.core.stats.Duels;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.GameRecord;
import dev.gooseify.core.stats.PlayerStats;
import dev.gooseify.core.stats.Playing;
import dev.gooseify.core.stats.Tag;
import dev.gooseify.core.util.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A player's stats as chat text with section-sign colour codes: the /gs card, chat tags, tab names, invite lines. */
public final class Card {
    private static final String DIM = "\u00a77", PLAIN = "\u00a7f", S = "\u00a7";

    private Card() {}

    public static String ratioColor(Settings settings, GameMode mode, double v) {
        var s = mode == GameMode.SKYWARS ? settings.kdrSteps() : mode == GameMode.DUELS ? settings.wlrSteps() : settings.fkdrSteps();
        return v < s.grey() ? "\u00a77" : v < s.white() ? "\u00a7f" : v < s.yellow() ? "\u00a7e" : v < s.gold() ? "\u00a76" : "\u00a7c";
    }

    // The nearest chat colour code to a tag's colour.
    static char colorCode(int rgb) {
        int r = rgb >> 16 & 0xFF, g = rgb >> 8 & 0xFF, b = rgb & 0xFF;
        if (r > 0xC0) return g > 0xC0 ? (b > 0xC0 ? 'f' : 'e') : g > 0x80 ? '6' : b > 0xC0 ? 'd' : 'c';
        if (g > 0xC0) return b > 0xC0 ? 'b' : 'a';
        return b > 0xC0 ? '9' : '7';
    }

    static String fixed(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    static String commas(int v) {
        return String.format(Locale.ROOT, "%,d", v);
    }

    private static String item(String label, String value) { return DIM + label + " " + value; }
    private static String streak(int ws) { return PLAIN + (ws < 0 ? "?" : commas(ws)); } // "?": hidden

    // Text a service or you wrote, for one line of chat: no line breaks, and "?" for emoji, which the game's font lacks.
    static String oneLine(String text) {
        StringBuilder out = new StringBuilder();
        text.codePoints().forEach(c -> {
            if (c < 0x20 || c == 0x7F) out.append(' ');
            else if (c > 0xFFFF) out.append('?');
            else out.append((char) c);
        });
        return out.toString();
    }

    /** Your own note's mark, or "". */
    public static String ownTag(PlayerStats s) {
        if (s.tags().isEmpty() || !s.tags().get(0).source().equals(Note.SOURCE)) return "";
        Tag t = s.tags().get(0);
        return S + colorCode(t.color()) + "[" + t.shortText() + "]";
    }

    static String headline(Settings settings, PlayerStats s, Playing now) {
        if (now.mode() == GameMode.DUELS) {
            GameRecord r = s.duels().of(now.duel());
            var title = Duels.title(now.duel(), r.wins());
            String first = title.text().isEmpty() ? item("Wins", PLAIN + commas(r.wins())) : S + title.color() + title.text();
            return first + "  " + item("WLR", ratioColor(settings, now.mode(), r.wlr()) + fixed(r.wlr())) + "  "
                    + item("KDR", PLAIN + fixed(r.kdr()));
        }
        double wlr = now.mode() == GameMode.SKYWARS ? s.sky().all().wlr() : s.bed(now).wlr();
        return s.levelText(now.mode()) + "  " + item(now.mode().ratioName(), ratioColor(settings, now.mode(), s.ratio(now))
                + fixed(s.ratio(now))) + "  " + item("WLR", PLAIN + fixed(wlr));
    }

    private static List<String> tagLines(PlayerStats s) {
        return s.tags().stream().map(t -> S + colorCode(t.color()) + oneLine(t.label()) + DIM
                + (t.source().equals(Note.SOURCE) ? "" : " from " + t.source())
                + (t.verified() ? "" : " (unverified)")
                + (t.reason().isEmpty() ? "" : " - " + oneLine(t.reason()))).toList();
    }

    /** The text shown when pointing at a chat tag. */
    public static String hover(Settings settings, PlayerStats s, Playing now) {
        StringBuilder out = new StringBuilder("\u00a7b" + s.name());
        if (s.state() == PlayerStats.State.OK) out.append(DIM).append(" in ").append(now.title()).append('\n').append(headline(settings, s, now));
        else if (s.state() == PlayerStats.State.NICKED) out.append(DIM).append(" is nicked");
        tagLines(s).forEach(line -> out.append('\n').append(line));
        return out.toString();
    }

    /** The /gs card. seen: games played together before. */
    public static List<String> lines(Settings settings, PlayerStats s, Playing now, int seen) {
        List<String> out = new ArrayList<>();
        String name = "\u00a7b" + s.name() + " ";
        switch (s.state()) {
            case OK -> figures(settings, s, now, name, out);
            case NICKED -> out.add(name + DIM + "isn't an account's name. A nick, or a typing mistake?");
            case NO_KEY -> out.add(name + DIM + "can't be looked up without a working Hypixel API key. Add it in the menu");
            case ERROR -> out.add(name + DIM + "couldn't be looked up (" + (s.error().isEmpty() ? "no reason given" : s.error()) + ")");
            case PENDING -> out.add(name + DIM + "couldn't be looked up in time. Try again in a moment");
        }
        out.addAll(tagLines(s));
        if (s.state() == PlayerStats.State.OK && incomplete(s)) out.add(DIM + "Not every tag service answered");
        if (seen > 0) out.add(DIM + "Played together " + PLAIN + seen + DIM + (seen == 1 ? " time before" : " times before"));
        return out;
    }

    private static boolean incomplete(PlayerStats s) {
        return s.tagState().failed() != 0 || s.tagState().pending() != 0;
    }

    private static void figures(Settings settings, PlayerStats s, Playing now, String name, List<String> out) {
        out.add(name + DIM + "in " + now.title());
        out.add(headline(settings, s, now));
        if (now.mode() == GameMode.BEDWARS) {
            var r = s.bed(now);
            String approx = s.extras().winstreakApprox() && now.bedwars() == 0 ? PLAIN + "~" : "";
            String more = item("Finals", PLAIN + commas(r.finals())) + "  " + item("Wins", PLAIN + commas(r.wins())) + "  "
                    + item("BBLR", PLAIN + fixed(r.bblr())) + "  " + item("WS", approx + streak(r.winstreak()));
            if (s.hasMonthly()) more += "  " + item("Monthly FKDR", ratioColor(settings, now.mode(), s.mfkdr()) + fixed(s.mfkdr()));
            out.add(more);
            return;
        }
        GameRecord r = now.mode() == GameMode.SKYWARS ? s.sky().all() : s.duels().of(now.duel());
        String more = item("Wins", PLAIN + commas(r.wins())) + "  " + item("Kills", PLAIN + commas(r.kills()));
        if (now.mode() == GameMode.DUELS) more += "  " + item("WS", streak(r.winstreak())) + "  " + item("Best", streak(r.bestWinstreak()));
        out.add(more);
    }

    private static String line(Settings settings, PlayerStats s, String what, Playing now) {
        StringBuilder line = new StringBuilder("\u00a7b" + s.name() + " " + DIM + what + "  ");
        if (s.state() == PlayerStats.State.OK) line.append(headline(settings, s, now));
        else line.append(s.state() == PlayerStats.State.NICKED ? "\u00a7cnicked" : "no stats");
        for (Tag t : s.tags()) {
            line.append("  " + S).append(colorCode(t.color())).append(oneLine(t.label())).append(t.verified() ? "" : " (unverified)");
            // What you wrote.
            if (t.source().equals(Note.SOURCE) && !t.reason().isEmpty()) line.append(DIM + " (").append(oneLine(t.reason())).append(')');
        }
        if (s.state() == PlayerStats.State.OK && incomplete(s)) line.append("  " + DIM + "not every tag service answered");
        return line.toString();
    }

    public static String inviteLine(Settings settings, PlayerStats s, String what) { return line(settings, s, what, Playing.OVERALL); }

    public static String mentionLine(Settings settings, PlayerStats s, Playing now) { return line(settings, s, "said your name", now); }

    public static boolean meetsInviteMinimum(Settings settings, PlayerStats s) {
        return s.state() != PlayerStats.State.OK || (s.fkdr() >= settings.inviteMinFkdr() && s.stars() >= settings.inviteMinStars());
    }

    /** What goes in front of a chat line; with no stats to show, only your note. */
    public static String chatTag(Settings settings, PlayerStats s, Playing now) {
        String dark = "\u00a78", own = ownTag(s);
        String end = (own.isEmpty() ? "" : own + " ") + "\u00a7r"; // your own note goes last, next to the name
        if (s.state() == PlayerStats.State.NICKED) return dark + "[\u00a7cNICK" + dark + "] " + end;
        if (s.state() != PlayerStats.State.OK) return end;
        return dark + "[" + ratioColor(settings, now.mode(), s.ratio(now)) + fixed(s.ratio(now)) + dark + "] " + end;
    }

    /** A tab list name with stats added. formatted: the game's team-formatted name. */
    public static String tabName(Settings settings, PlayerStats s, Playing now, String formatted) {
        String own = ownTag(s).isEmpty() ? "" : " " + ownTag(s);
        if (s.state() == PlayerStats.State.NICKED) return formatted + " \u00a7cNICK" + own;
        if (s.state() != PlayerStats.State.OK) return formatted + own;
        String after = "\u00a7r" + formatted + " " + ratioColor(settings, now.mode(), s.ratio(now)) + fixed(s.ratio(now)) + own;
        if (now.mode() != GameMode.DUELS) return s.levelText(now.mode()) + " " + after;
        var title = Duels.title(now.duel(), s.duels().of(now.duel()).wins()); // no stars there: the title, if any
        return title.text().isEmpty() ? after : DIM + "[" + S + title.color() + title.text() + DIM + "] " + after;
    }

    /** The line over a player's head: their level, their ratio or both. "" with neither. */
    public static String overName(Settings settings, PlayerStats s, Playing now, boolean level, boolean ratio) {
        String own = ownTag(s);
        if (s.state() == PlayerStats.State.NICKED) return "\u00a7cNICK" + (own.isEmpty() ? "" : " " + own);
        if (s.state() != PlayerStats.State.OK) return own;
        List<String> parts = new ArrayList<>();
        if (level && now.mode() != GameMode.DUELS) parts.add(s.levelText(now.mode()));
        if (ratio || now.mode() == GameMode.DUELS) parts.add(ratioColor(settings, now.mode(), s.ratio(now)) + fixed(s.ratio(now)));
        if (!own.isEmpty()) parts.add(own);
        return String.join(" ", parts);
    }

    static String plainAfterName(Settings settings, PlayerStats s) {
        String plain = Text.stripColors(inviteLine(settings, s, ""));
        return plain.substring(Math.min(s.name().length(), plain.length())).stripLeading(); // the title has the name
    }
}
