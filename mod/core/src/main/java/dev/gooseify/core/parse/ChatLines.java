package dev.gooseify.core.parse;

import dev.gooseify.core.util.Text;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Hypixel's chat lines. "plain" means without colour codes. */
public final class ChatLines {
    /** leader: "" when it's their own party. */
    public record PartyInvite(String from, String leader) {}

    // "[150\u272b] [MVP+] Name: hi", "Party > [VIP] Name: hi", "Guild > Name [TAG]: hi", "From [MVP+] Name: hi".
    private static final Pattern SENDER = Pattern.compile(
            "^(?:(?:Party|Guild|Officer|Team|TEAM) > |From |To )?((?:\\[[^\\]]+\\] )*)([A-Za-z0-9_]{1,16})(?: \\[[^\\]]+\\])?: ");
    // Server lines shaped like chat ("ONLINE: a, b" from /who, "Tip: ...").
    private static final Set<String> SERVER_WORDS = Set.of("ONLINE", "Tip", "TIP", "Note", "NOTE", "Warning", "WARNING",
            "Hint", "Reminder", "Objective", "Winner", "Winners", "WINNER", "Kills", "Leader", "Team", "Teams", "Discord",
            "Website", "Store", "Forums", "Map", "Mode", "Players", "Server", "Time", "Rewards", "Damage", "Health",
            "Moderators", "Members", "Reason", "Link", "Click", "Friends", "https", "http");
    private static final Pattern INVITE = Pattern.compile(
            "\\s*(?:\\[[^\\]]+\\] )*(\\w{1,16}) has invited you to join (?:their|(?:\\[[^\\]]+\\] )*(\\w{1,16})'s) party!\\s*");
    private static final Pattern COMMAND = Pattern.compile("\\s*/gs(?:\\s+(.*?))?\\s*", Pattern.CASE_INSENSITIVE);
    private static final Pattern NAME = Pattern.compile("\\w{1,16}");
    private static final Pattern SET_OFF_BY = Pattern.compile("set off by (\\w[\\w ]{0,40}?) ?!", Pattern.CASE_INSENSITIVE);
    private static final Pattern CASTLE_BED = Pattern.compile("(?:Red|Blue|Green|Yellow|Aqua|White|Pink|Gray) Bed: [^:]*");
    private static final Pattern DUEL_SUMMARY = Pattern.compile(" *[A-Za-z' ]*Duels? - \\d+:\\d\\d(?:\\.\\d+)? *");
    // The traps from the upgrades shop, by all the names they've had.
    private static final String[][] TRAPS = {
            {"it's a trap", "It's a Trap! (blindness and slowness)"},
            {"counter-offensive", "Counter-Offensive Trap (your team gets speed)"},
            {"alarm", "Alarm Trap (invisible players revealed)"},
            {"miner fatigue", "Miner Fatigue Trap"},
            {"blindness trap", "Blindness Trap"},
            {"reveal", "Reveal Trap (the intruder is shown to you)"}};

    private ChatLines() {}

    /** Who said it, or "" if it isn't a player's chat line. */
    public static String sender(String plain) {
        Matcher m = SENDER.matcher(plain);
        // "[SHOUT] [RED] [MVP+] Name: hi" is covered by the bracketed prefixes.
        if (!m.find() || m.group(1).contains("[NPC]")) return "";
        return m.group(1).isEmpty() && SERVER_WORDS.contains(m.group(2)) ? "" : m.group(2);
    }

    /** Whether the server drew the sender as moving gibberish, as it does with names it hides. */
    public static boolean hidesSender(String formatted) {
        int said = formatted.indexOf(": ");
        return said >= 0 && Text.lower(formatted.substring(0, said)).contains("\u00a7k");
    }

    public static boolean isPrivate(String plain) {
        return List.of("Party > ", "Guild > ", "Officer > ", "From ", "To ").stream().anyMatch(plain::startsWith);
    }

    public static Optional<PartyInvite> partyInvite(String plain) {
        for (String line : plain.split("\n")) {
            Matcher m = INVITE.matcher(line);
            if (m.matches()) return Optional.of(new PartyInvite(m.group(1), m.group(2) == null ? "" : m.group(2)));
        }
        return Optional.empty();
    }

    /** The name after /gs ("" if there's none, or it isn't a name); empty if it's another command. */
    public static Optional<String> lookupCommand(String typed) {
        Matcher m = COMMAND.matcher(typed);
        if (!m.matches()) return Optional.empty();
        String who = m.group(1) == null ? "" : m.group(1);
        return Optional.of(NAME.matcher(who).matches() ? who : "");
    }

    /** A message from the server rather than a player: no "name: text". */
    public static boolean isServerLine(String plain) {
        return !plain.contains(": ") || CASTLE_BED.matcher(plain).matches(); // Castle names the bed first
    }

    public static boolean duelEnded(String plain) {
        return isServerLine(plain) && (plain.contains("WINNER!") || DUEL_SUMMARY.matcher(plain).matches());
    }

    /** "Build height limit reached!", in chat or above the hotbar. */
    public static boolean tooHigh(String plain) {
        String lower = Text.lower(plain).strip();
        return lower.contains("height limit") && lower.length() < 80 && !lower.contains(":");
    }

    public static boolean trapWentOff(String lower) {
        return lower.contains("trap") && (lower.contains("triggered") || lower.contains("set off")) && !lower.contains("purchased");
    }

    /** "Alarm Trap (...)", or "" if it doesn't say. */
    public static String trapName(String lower) {
        String which = "";
        for (String[] trap : TRAPS) if (lower.contains(trap[0])) which = trap[1];
        return which;
    }

    /** "Bob from Red team" or "Red team"; "" if it doesn't say. */
    public static String trapSetOffBy(String plain) {
        Matcher m = SET_OFF_BY.matcher(plain);
        return m.find() ? m.group(1) : "";
    }

    /** One name for a server: chat says "mini12A" and "mega3B" where the sidebar says "m12A" and "M3B". */
    public static String shortServer(String server) {
        return dev.gooseify.core.data.Encounters.serverId(server);
    }

    /** A game server's name, as "Sending you to" gives it. */
    public static boolean isGameServer(String server) {
        return server.startsWith("mini") || server.startsWith("mega");
    }

    /** The names in a "/who" reply, or empty if it isn't one. */
    public static Optional<List<String>> whoList(String plain) {
        if (!plain.startsWith("ONLINE: ")) return Optional.empty();
        return Optional.of(List.of(plain.substring(8).split(", ")));
    }

    /** name as a whole word in msg, from the given index. */
    public static boolean hasName(String msg, String name, int from) {
        if (name.isEmpty()) return false;
        for (int at = msg.indexOf(name, from); at >= 0; at = msg.indexOf(name, at + 1)) {
            int end = at + name.length();
            if ((at == 0 || !nameChar(msg.charAt(at - 1))) && (end >= msg.length() || !nameChar(msg.charAt(end)))) return true;
        }
        return false;
    }

    static boolean nameChar(char c) {
        return c == '_' || (c < 128 && Character.isLetterOrDigit(c));
    }

    /** The colour code of the letter at index in the line without its codes. 'f' where there's none. */
    public static char colourAt(String formatted, int index) {
        char colour = 'f';
        int seen = 0;
        for (int i = 0; i < formatted.length(); ++i) {
            if (formatted.charAt(i) == '\u00a7' && i + 1 < formatted.length()) {
                char code = Character.toLowerCase(formatted.charAt(++i));
                if (Character.digit(code, 16) >= 0) colour = code;
                else if (code == 'r') colour = 'f';
            } else if (seen++ == index) {
                break;
            }
        }
        return colour;
    }

    /** A chat line as received, without colours and trailing space or line ends. */
    public static String clean(String text) {
        return Text.stripColors(text).replaceFirst("[\\r\\n ]+$", "");
    }
}
