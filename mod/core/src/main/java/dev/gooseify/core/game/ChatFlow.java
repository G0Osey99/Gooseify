package dev.gooseify.core.game;

import dev.gooseify.core.NoticeKind;
import dev.gooseify.core.data.LiveCounts.Event;
import dev.gooseify.core.parse.ChatLines;
import dev.gooseify.core.parse.Place;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.Hypixel;
import dev.gooseify.core.util.Text;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What each chat line does. */
final class ChatFlow {
    private static final Pattern QUIT = Pattern.compile("(\\w{1,16}) has quit!");
    private static final Pattern JOINED = Pattern.compile("(\\w{1,16}) has joined \\((\\d{1,3})/(\\d{1,3})\\)!");
    private static final long MENTION_EVERY_MS = 5 * 60_000;

    private final Services services;
    private final Match match;
    private final Places places;
    private final Autoplay autoplay;
    private final Lookups lookups;
    private final Alerts alerts;
    private final Map<String, Long> mentioned = new HashMap<>();
    private PartyJoin group = new PartyJoin(0, 0, 0, false);
    private int groupTick = -1;
    boolean stalled;

    ChatFlow(Services services, Match match, Places places, Autoplay autoplay, Lookups lookups, Alerts alerts) {
        this.services = services;
        this.match = match;
        this.places = places;
        this.autoplay = autoplay;
        this.lookups = lookups;
        this.alerts = alerts;
    }

    /** tick: the client tick it arrived in, or -1 when read from latest.log. True: hide it from chat. */
    boolean message(String text, int tick) {
        String msg = ChatLines.clean(text);
        match.chatReadable = tick >= 0;
        // Centred with spaces. The whole line, since anyone can type it after their name.
        if (msg.stripLeading().equals("Protect your bed and destroy the enemy beds.")) {
            gameStartLine();
            return false;
        }
        if (autoplay.onLocraw(msg)) return true;
        countForSession(msg);
        followGame(msg);
        alerts.chat(msg);
        match.party.onLine(msg, services.session().self());
        // latest.log splits messages up, so invites and join groups are only seen in the game's own chat.
        if (tick >= 0 && gameChat(text, msg, tick)) return false;
        lobbyTalk(text, msg);
        lobbyLine(msg);
        return false;
    }

    private void gameStartLine() {
        if (match.place == Place.HUB) return; // Housing lets its owners send any line
        // A Bed Wars duel says this too, but counts towards Duels.
        if (match.mode == GameMode.BEDWARS) {
            services.session().gameStarted();
            match.live.clear();
            match.upgrades.clear();
        }
        services.session().startClock(match.mode);
        autoplay.gameStarted();
    }

    // True: nothing more to do with this line.
    private boolean gameChat(String text, String msg, int tick) {
        var invite = ChatLines.partyInvite(msg);
        if (invite.isPresent()) {
            lookups.invite(invite.get().from(), invite.get().leader());
            return true;
        }
        if (!ChatLines.hidesSender(text)) watchForYourName(msg);
        // A party is moved into the pregame lobby together, so its members' join lines share a tick. Hypixel scrambles
        // the names, but the count is all that's needed.
        Matcher joined = JOINED.matcher(msg);
        if (!joined.matches()) return false;
        if (stalled) return true; // lines pile up while the game loads: these didn't arrive together
        if (groupTick != tick) flushJoins();
        groupTick = tick;
        boolean you = group.includesYou() || joined.group(1).equals(services.session().self()); // yours isn't scrambled
        group = new PartyJoin(group.size() + 1, Integer.parseInt(joined.group(2)), Integer.parseInt(joined.group(3)), you);
        return true;
    }

    void flushJoins() {
        PartyJoin j = group;
        dropJoins();
        if (j.size() < 2) return; // one player: not a party
        match.parties.add(j);
        boolean sure = j.size() > 2; // two solo players often land in the same tick; three rarely do
        String prefix = !sure ? "Possible party of " : j.includesYou() ? "Your party of " : "Party of ";
        services.out().print(prefix + "\u00a7e" + j.size() + "\u00a7r joined (" + j.lobbyCount() + "/" + j.lobbyMax() + ")");
        if (j.includesYou()) return;
        services.out().notify(NoticeKind.PARTY, (sure ? "Party of " : "Possible party of ") + j.size() + " joined",
                "Lobby now " + j.lobbyCount() + "/" + j.lobbyMax(), 0xFFFF55);
    }

    private void dropJoins() {
        group = new PartyJoin(0, 0, 0, false);
        groupTick = -1;
    }

    // Kill feed and bed lines are server messages. Player chat has "name: text", so skip anything with ": ".
    private void countForSession(String msg) {
        String self = services.session().listedAs();
        if (msg.contains(": ") || match.place == Place.HUB || self.isEmpty() || match.mode != GameMode.BEDWARS) return;
        if (msg.endsWith("FINAL KILL!")) {
            String dead = msg.split(" ", 2)[0].replaceFirst("'s$", ""); // "<them>" or "<them>'s heart was ..."
            if (dead.equals(self)) services.session().count(Event.FINAL_DEATH);
            else if (ChatLines.hasName(msg, self, 0)) services.session().count(Event.FINAL);
        } else if (msg.startsWith("BED DESTRUCTION > Your Bed")) {
            services.session().count(Event.BED_LOST);
        } else if (msg.startsWith("BED DESTRUCTION > ") && ChatLines.hasName(msg, self, 18)) {
            services.session().count(Event.BED);
        }
    }

    // Deaths, final kills and beds, for who is out or respawning and for this game's own counts.
    private void followGame(String msg) {
        if (match.mode != GameMode.BEDWARS || match.place != Place.GAME || !ChatLines.isServerLine(msg)) return;
        match.live.onLine(msg, match::isPlayer, services.session().listedAs(), services.clock().millis());
        match.upgrades.onLine(msg);
    }

    // Someone said your name: their stats, once per person every few minutes.
    private void watchForYourName(String msg) {
        if (!services.settings().mentionStats()) return;
        String self = services.session().self(), from = ChatLines.sender(msg);
        if (self.isEmpty() || from.isEmpty() || from.equals(self) || ChatLines.isPrivate(msg)) return;
        if (!ChatLines.hasName(Text.lower(msg), Text.lower(self), msg.indexOf(": ") + 2)) return;
        long now = services.clock().millis();
        mentioned.values().removeIf(at -> now - at > MENTION_EVERY_MS);
        if (mentioned.putIfAbsent(from, now) == null) lookups.mention(from);
    }

    // Hypixel scrambles the names in a pregame lobby, but not in front of what someone says there. So whoever talks is
    // in the list at once, and the tab list brings everyone else when the game starts.
    private void lobbyTalk(String text, String msg) {
        if (!match.waiting(services.clock().millis()) || ChatLines.isPrivate(msg) || ChatLines.hidesSender(text)) return;
        String name = ChatLines.sender(msg);
        if (name.isEmpty() || match.isPlayer(name) || name.equals(services.session().self()) || name.equals(services.session().listedAs())) return;
        match.players.add(name);
        services.hypixel().request(name, Hypixel.Priority.LOBBY);
    }

    private void lobbyLine(String msg) {
        // Of the server's own lines only /who gives real names: pregame join lines are scrambled, so looking those up
        // would mark everyone as nicked.
        var who = ChatLines.whoList(msg);
        Matcher quit = QUIT.matcher(msg);
        if (who.isPresent()) {
            match.players.clear();
            match.players.addAll(who.get());
            who.get().forEach(n -> services.hypixel().request(n, Hypixel.Priority.LOBBY));
        } else if (quit.matches()) {
            match.players.remove(quit.group(1));
        } else if (msg.equals("You have been eliminated!")) {
            services.session().refresh(); // your result for this game is final
            services.session().stopClock();
            autoplay.eliminated();
        } else if (gameOver(msg)) {
            services.session().refresh();
            services.session().stopClock();
            autoplay.gameEnded();
        } else if (msg.startsWith("Sending you to ")) {
            dropJoins(); // joins from the old server's tick don't carry over
            places.movedTo(msg.substring(15).replaceFirst("[! ]+$", ""));
        }
    }

    // The end-of-game summary.
    private boolean gameOver(String msg) {
        return (msg.contains("1st Killer - ") && ChatLines.isServerLine(msg))
                || (match.mode == GameMode.DUELS && match.place == Place.GAME && ChatLines.duelEnded(msg));
    }
}
