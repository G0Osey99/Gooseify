package dev.gooseify.core.parse;

import java.util.regex.Pattern;

/** A part of Hypixel's chat to look at by itself, and the command that talks to the same people. */
public enum ChatTab {
    ALL("All", ""), PARTY("Party", "/pc "), GUILD("Guild", "/gc "), PRIVATE("Private", "/r ");

    /** What we put in front of a line: the time, or a ratio. A rank goes with it, which does no harm. */
    private static final Pattern ADDED = Pattern.compile("^(?:\\[[^\\]]*\\] )+");
    // "Al joined the party.", "You are not in a party", but not our own "Party of 3 joined (8/16)".
    private static final Pattern ABOUT_PARTY = Pattern.compile("\\bparty\\b(?! of )", Pattern.CASE_INSENSITIVE);
    private static final Pattern PARTY_LIST = Pattern.compile("^(?:Party (?:Leader|Moderators|Members)|You'll be partying with): ");

    public final String label, command;

    ChatTab(String label, String command) {
        this.label = label;
        this.command = command;
    }

    /** plain: a line without colour codes. */
    public boolean has(String plain) {
        if (this == ALL) return true;
        String line = ADDED.matcher(plain.strip()).replaceFirst("");
        ChatKind kind = ChatKind.of(line);
        return switch (this) {
            case PARTY -> kind == ChatKind.PARTY || PARTY_LIST.matcher(line).find()
                    || kind == ChatKind.OTHER && ChatLines.isServerLine(line) && ABOUT_PARTY.matcher(line).find();
            case GUILD -> kind == ChatKind.GUILD || kind == ChatKind.GUILD_STATUS;
            default -> kind == ChatKind.PRIVATE;
        };
    }
}
