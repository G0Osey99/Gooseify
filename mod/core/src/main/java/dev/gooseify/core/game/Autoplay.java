package dev.gooseify.core.game;

import com.google.gson.JsonElement;
import dev.gooseify.core.parse.Place;
import dev.gooseify.core.stats.Bedwars;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.util.Json;
import dev.gooseify.core.util.Text;
import java.util.Map;

/** AutoGG, AutoGL and auto requeue: what to send, and when. Everything is off until turned on. */
final class Autoplay {
    private static final long CHAT_DELAY_MS = 1000; // after the trigger, so the line doesn't land in the same tick
    private static final long ASK_AFTER_MS = 2000;  // an early /locraw can be answered by the server you came from
    private static final long ANSWER_WITHIN_MS = 10_000;
    private static final Map<String, String> NAMES = Map.of("bedwars_eight_one", "Solo", "bedwars_eight_two", "Doubles",
            "bedwars_four_three", "3v3v3v3", "bedwars_four_four", "4v4v4v4", "bedwars_two_four", "4v4");

    private final Services services;
    private final Match match;
    private long ggAt = -1, glAt = -1, requeueAt = -1; // -1: nothing pending
    private boolean menuOpen, ggSent, glSent, requeueSent;
    private String mode = "", modeServer = "", locrawServer = "", lastServer = "";
    private long locrawAskedAt = -1, placeSince;
    private Place lastPlace = Place.UNKNOWN;

    Autoplay(Services services, Match match) {
        this.services = services;
        this.match = match;
    }

    static String modeName(String id) { return NAMES.getOrDefault(id, id); }

    void gameStarted() {
        ggSent = requeueSent = false;
        ggAt = requeueAt = -1;
        if (services.settings().autoGl() && !glSent) glAt = services.clock().millis() + CHAT_DELAY_MS;
    }

    void gameEnded() {
        if (match.place == Place.HUB && !match.gameHere) return; // a game this doesn't cover
        var s = services.settings();
        if (s.autoGg() && !ggSent && ggAt < 0) ggAt = services.clock().millis() + CHAT_DELAY_MS;
        if (s.autoRequeue()) scheduleRequeue();
    }

    void eliminated() {
        var s = services.settings();
        if (s.autoRequeue() && s.requeueOnElimination()) scheduleRequeue();
    }

    // Requeue knows Bed Wars' modes only; from another game it would send you to the last of those. Other games read as
    // a hub with Bed Wars' mode, so there must have been a game here too.
    private void scheduleRequeue() {
        if (match.mode != GameMode.BEDWARS || !match.gameHere || requeueSent || requeueAt >= 0) return;
        if (menuOpen) { // not this game
            requeueSent = true;
            services.out().print("Not requeueing: the menu is open.");
            return;
        }
        double seconds = services.settings().requeueDelaySeconds();
        requeueAt = services.clock().millis() + (long) (seconds * 1000);
        if (modeKnown()) {
            services.out().print("Requeueing into " + modeName(mode) + " in " + (int) seconds + " s. Open the menu to cancel.");
        }
    }

    // Whether the mode is this server's, not one from an earlier game.
    private boolean modeKnown() { return !mode.isEmpty() && modeServer.equals(match.gameKey()); }

    void leftServer() {
        ggAt = glAt = requeueAt = -1;
        ggSent = glSent = requeueSent = false;
    }

    void setMenuOpen(boolean open) {
        menuOpen = open;
        if (!open || requeueAt < 0) return;
        requeueAt = -1;
        requeueSent = true; // not again this game
        services.out().print("Requeue cancelled.");
    }

    /** A /locraw reply. True: it answers ours, so it should be hidden from chat. */
    boolean onLocraw(String plain) {
        if (!plain.startsWith("{") || !plain.contains("\"server\"")) return false;
        JsonElement reply = Json.parse(plain);
        if (!reply.isJsonObject()) return false;
        boolean ours = locrawAskedAt >= 0 && services.clock().millis() - locrawAskedAt < ANSWER_WITHIN_MS;
        if (ours) locrawAskedAt = -1;
        String type = Json.str(reply, "gametype"), found = Json.str(reply, "mode");
        if (type.equals("BEDWARS") && !found.isEmpty() && !found.equals("LOBBY")) {
            mode = Text.lower(found);
            modeServer = locrawServer;
            if (ours) match.bedwars = Bedwars.modeFrom(mode);
        }
        return ours;
    }

    void tick() {
        long now = services.clock().millis();
        askMode(now);
        var s = services.settings();
        if (glAt >= 0 && now >= glAt) {
            glAt = -1;
            glSent = true;
            say(s.glText(), true);
        }
        if (ggAt >= 0 && now >= ggAt) {
            ggAt = -1;
            ggSent = true;
            say(s.ggText(), false);
        }
        if (requeueAt >= 0 && now >= requeueAt) requeue(s.autoRequeue());
    }

    private void requeue(boolean stillOn) {
        requeueAt = -1;
        requeueSent = true;
        if (!stillOn) return; // turned off while it was pending
        if (modeKnown()) services.out().send("/play " + mode);
        else services.out().print("Can't requeue: the mode isn't known yet.");
    }

    // For everyone to see. In a Bed Wars game with teams, all chat only reaches your team and /shout is what everyone sees.
    private void say(String text, boolean playing) {
        if (text.isEmpty()) return;
        boolean shout = playing && match.mode == GameMode.BEDWARS && match.teamMode;
        services.out().send(text.startsWith("/") ? text : (shout ? "/shout " : "/ac ") + text);
    }

    // Asks which mode this is, once per pregame or game server, so requeue knows what to /play. Only when game chat is
    // readable, so the answer can be hidden.
    private void askMode(long now) {
        String server = match.gameKey();
        if (match.place != lastPlace || !server.equals(lastServer) || match.arriving(now)) {
            lastPlace = match.place;
            lastServer = server;
            placeSince = now;
        }
        boolean here = match.mode == GameMode.BEDWARS && (match.place == Place.PREGAME || match.place == Place.GAME);
        if (services.settings().autoRequeue() && here && match.chatReadable && !server.isEmpty()
                && !server.equals(locrawServer) && now - placeSince >= ASK_AFTER_MS) {
            locrawServer = server;
            locrawAskedAt = now;
            services.out().send("/locraw");
        }
    }
}
