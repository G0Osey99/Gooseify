package dev.gooseify.core.parse;

import java.util.regex.Pattern;

/** What sort of line this is on Hypixel, for hiding some of them. */
public enum ChatKind {
    LOBBY_JOIN, ANNOUNCEMENT, FIND, FRIEND_STATUS, GUILD_STATUS, PARTY, GUILD, PRIVATE, OTHER;

    private static final String NAME = "(?:\\[[^\\]]+\\] )*\\w{1,16}";
    // " >>> [MVP++] Name joined the lobby! <<<", "Name slid into the lobby!".
    private static final Pattern JOIN = Pattern.compile("\\s*(?:>>> )?" + NAME + " (?:joined|slid into|spooked into) the lobby!(?: <<<)?\\s*");
    private static final Pattern STATUS = Pattern.compile("(Friend|Guild) > " + NAME + " (?:joined|left)\\.");
    private static final Pattern TALK = Pattern.compile("(Party|Guild|Officer) > " + NAME + "(?: \\[[^\\]]+\\])?:(?: .*)?", Pattern.DOTALL);
    private static final Pattern MESSAGE = Pattern.compile("(?:From|To) " + NAME + ":(?: .*)?", Pattern.DOTALL);
    private static final Pattern FOUND = Pattern.compile("\\W*" + NAME + " (?:has )?found an? .*Mystery Box!?\\s*");
    private static final Pattern BANS = Pattern.compile(
            "(?:Watchdog has banned|Staff have banned an additional) [\\d,]+ (?:players )?in the last (?:7 days|week)\\.?|Blacklisted modifications are a bannable offense!");

    /** plain: a line without colour codes. */
    public static ChatKind of(String plain) {
        String line = plain.strip();
        if (JOIN.matcher(line).matches()) return LOBBY_JOIN;
        var status = STATUS.matcher(line);
        if (status.matches()) return status.group(1).equals("Friend") ? FRIEND_STATUS : GUILD_STATUS;
        var talk = TALK.matcher(line);
        if (talk.matches()) return talk.group(1).equals("Party") ? PARTY : GUILD;
        if (MESSAGE.matcher(line).matches()) return PRIVATE;
        if (line.startsWith("[WATCHDOG ANNOUNCEMENT]") || BANS.matcher(line).matches()) return ANNOUNCEMENT;
        return FOUND.matcher(line).matches() ? FIND : OTHER;
    }
}
