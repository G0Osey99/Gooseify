package dev.gooseify.core.parse;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Who is in your party, as far as chat has said. */
public final class PartyList {
    private static final String NAME = "(?:\\[[^\\]]+\\] )*(\\w{1,16})";
    private static final Pattern JOINED_THEIRS = Pattern.compile("You have joined " + NAME + "'s party!");
    private static final Pattern WITH = Pattern.compile("You'll be partying with: (.+)");
    private static final Pattern JOINED = Pattern.compile(NAME + " joined the party\\.");
    private static final Pattern GONE = Pattern.compile(NAME
            + " (?:has left the party|has been removed from the party|was removed from (?:the|your) party because they disconnected)\\.");
    private static final Pattern PASSED_ON = Pattern.compile("The party was transferred to " + NAME + " because " + NAME + " left");
    private static final Pattern OVER = Pattern.compile("(?:You left the party\\.|You are not (?:currently )?in a party\\.?"
            + "|You have been kicked from the party by .+|" + NAME + " has disbanded the party!|The party was disbanded because .+)");
    private static final Pattern LIST = Pattern.compile("Party Members \\(\\d+\\)");
    private static final Pattern LISTED = Pattern.compile("Party (?:Leader|Moderators|Members): (.+)");
    private static final Pattern SAYS = Pattern.compile("^Party > " + NAME + "(?: \\[[^\\]]+\\])?: ");
    private static final Pattern WORD = Pattern.compile("[A-Za-z0-9_]{1,16}");

    private final Set<String> names = new HashSet<>();
    private String self = "";

    public boolean has(String name) { return names.contains(name); }
    public int size() { return names.size(); }

    /** message: without colours; may have several lines. */
    public void onLine(String message, String me) {
        if (!me.equals(self)) { // another account
            names.clear();
            self = me;
        }
        for (String line : message.split("\n")) line(line.replaceFirst("[ \r]+$", ""));
    }

    private void line(String l) {
        Matcher m;
        if ((m = JOINED_THEIRS.matcher(l)).matches()) {
            names.clear();
            add(m.group(1));
        } else if ((m = WITH.matcher(l)).matches() || (m = JOINED.matcher(l)).matches() || (m = LISTED.matcher(l)).matches()) {
            add(m.group(1));
        } else if ((m = GONE.matcher(l)).matches()) {
            names.remove(m.group(1));
        } else if ((m = PASSED_ON.matcher(l)).matches()) {
            names.remove(m.group(2));
        } else if (OVER.matcher(l).matches() || LIST.matcher(l).matches()) {
            names.clear();
        } else if ((m = SAYS.matcher(l)).find()) {
            add(m.group(1));
        }
    }

    // Ranks are in brackets, and /party list puts a dot after each name for whether they're online.
    private void add(String list) {
        String plain = list.replaceAll("\\band \\d+ other players?.*$", "").replaceAll("\\[[^\\]]*\\]", " ");
        Matcher words = WORD.matcher(plain);
        while (words.find()) {
            String n = words.group();
            if (!n.equals(self) && !n.equals("and")) names.add(n);
        }
    }
}
