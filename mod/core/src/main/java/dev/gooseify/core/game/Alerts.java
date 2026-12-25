package dev.gooseify.core.game;

import dev.gooseify.core.NoticeKind;
import dev.gooseify.core.data.Note;
import dev.gooseify.core.parse.ChatLines;
import dev.gooseify.core.parse.Place;
import dev.gooseify.core.stats.PlayerStats;
import dev.gooseify.core.stats.Tag;
import dev.gooseify.core.util.Text;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Corner notifications: beds, your trap, and tagged players in your lobby. */
final class Alerts {
    private static final long SAME_TRAP_MS = 4000;
    private static final Pattern OTHER_BED = Pattern.compile("BED DESTRUCTION > ([A-Z][a-z]+) Bed (.+)");

    private final Services services;
    private final Match match;
    private final Set<String> told = new HashSet<>();
    private String toldOn = "";
    private long trapAt = Long.MIN_VALUE / 2;

    Alerts(Services services, Match match) {
        this.services = services;
        this.match = match;
    }

    /** msg: a chat line without colours. Player chat is ignored. */
    void chat(String msg) {
        if (!ChatLines.isServerLine(msg)) return;
        if (msg.startsWith("BED DESTRUCTION > Your Bed")) {
            services.out().notify(NoticeKind.BED, "Your bed is gone", msg.substring(18), 0xFF5555);
        } else if (match.place == Place.GAME && msg.equals("All beds have been destroyed!")) {
            services.out().notify(NoticeKind.BED, "All beds destroyed", "Nobody respawns from here on", 0xFF5555);
        } else {
            bedOrTrap(msg);
        }
    }

    private void bedOrTrap(String msg) {
        Matcher bed = OTHER_BED.matcher(msg);
        if (bed.matches()) {
            String how = Character.toUpperCase(bed.group(2).charAt(0)) + bed.group(2).substring(1);
            services.out().notify(NoticeKind.OTHER_BED, bed.group(1) + " bed destroyed", how, 0xFFAA00);
        } else if (match.place == Place.GAME && ChatLines.trapWentOff(Text.lower(msg))) {
            trap(msg);
        }
    }

    void title(String title, String subtitle) {
        String text = Text.stripColors(title) + " " + Text.stripColors(subtitle);
        if (match.place == Place.GAME && ChatLines.trapWentOff(Text.lower(text))) trap(text);
    }

    // Hypixel announces it both ways, so one alert covers both: a second within a few seconds is the same trap.
    private void trap(String text) {
        long now = services.clock().millis();
        if (now - trapAt < SAME_TRAP_MS) return;
        trapAt = now;
        match.upgrades.trapWentOff(Text.lower(text));
        String which = ChatLines.trapName(Text.lower(text)), by = ChatLines.trapSetOffBy(text);
        String body = by.isEmpty() ? (which.isEmpty() ? "An enemy walked into your base" : which)
                : (which.isEmpty() ? "" : which + ", ") + "by " + by;
        services.out().notify(NoticeKind.TRAP, "Trap set off", body, 0xFFAA00);
    }

    /** One for each player in your lobby who carries a warning tag, once per server. */
    void taggedPlayers() {
        if (!match.gameKey().equals(toldOn)) {
            toldOn = match.gameKey();
            told.clear();
        }
        String self = services.session().listedAs();
        for (String name : match.players) {
            if (!name.equals(self) && !told.contains(name)) warn(services.player(name));
        }
    }

    private void warn(PlayerStats s) {
        var warnings = s.tags().stream().filter(t -> !t.info() && t.verified()).toList();
        if (warnings.isEmpty()) return;
        StringBuilder body = new StringBuilder();
        for (Tag t : warnings) {
            body.append(body.isEmpty() ? "" : "\n").append(t.source()).append(": ").append(t.label());
            if (t.source().equals(Note.SOURCE) && !t.reason().isEmpty()) body.append(" (").append(t.reason()).append(')');
        }
        told.add(s.name());
        services.out().notify(NoticeKind.TAGGED, s.name() + " is tagged", body.toString(), warnings.get(0).color());
    }
}
