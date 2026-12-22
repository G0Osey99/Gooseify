package dev.gooseify.core.game;

import dev.gooseify.core.parse.ChatLines;
import dev.gooseify.core.parse.Place;
import dev.gooseify.core.parse.Sidebar;
import dev.gooseify.core.stats.GameMode;

/** Hub, pregame lobby or game, from the sidebar and "Sending you to". */
final class Places {
    private static final long NO_SIDEBAR_MS = 5000;

    private final Services services;
    private final Match match;
    private final Autoplay autoplay;
    private boolean hubOnce, gone, foreignBefore, toldForeign;
    private long emptySince = -1;
    private Place lastKnown = Place.UNKNOWN;

    Places(Services services, Match match, Autoplay autoplay) {
        this.services = services;
        this.match = match;
        this.autoplay = autoplay;
    }

    /** You're somewhere else. server: where to, if chat said. */
    void movedTo(String server) {
        services.session().stopClock();
        services.session().leftServer();
        autoplay.leftServer();
        services.session().refresh(); // a game you were in may have just been saved
        services.hypixel().leaveLobby();
        match.movedTo(server, services.clock().millis());
    }

    void sidebar(Sidebar s) {
        warnForeign(s.foreign());
        if (doubtfulHub(s)) return;
        if (movedUnannounced(s.place(), s.serverId())) {
            movedTo("");
            match.sidebarServer = s.serverId();
            if (s.serverId().isEmpty()) match.leftServer = "";
        }
        // It says nothing about where you are now.
        if (match.arriving(services.clock().millis()) && s.serverId().equals(match.leftServer)) return;
        apply(s);
    }

    // Said once, after two readings in a row.
    private void warnForeign(boolean foreign) {
        if (foreign && foreignBefore && !toldForeign) {
            toldForeign = true;
            services.out().print("Hypixel isn't in English here, and Gooseify only reads English. Change it with /language.");
        }
        foreignBefore = foreign;
    }

    // A sidebar caught while it's rebuilt can read as a hub. On the same server that takes two in a row, since leaving a
    // game forgets everything about it.
    private boolean doubtfulHub(Sidebar s) {
        boolean doubtful = s.place() == Place.HUB && (match.place == Place.GAME || match.place == Place.PREGAME)
                && !match.sidebarServer.isEmpty() && (s.serverId().isEmpty() || s.serverId().equals(match.sidebarServer));
        boolean ignore = doubtful && !hubOnce;
        hubOnce = ignore;
        return ignore;
    }

    // Follows moves chat didn't announce: a disconnect, Limbo, or a line never seen.
    private boolean movedUnannounced(Place p, String id) {
        if (p == Place.UNKNOWN) { // no sidebar: for a moment, that says nothing
            long now = services.clock().millis();
            if (emptySince < 0) emptySince = now;
            if (gone || now - emptySince < NO_SIDEBAR_MS) return false;
            gone = true;
            return !match.players.isEmpty() || !match.server.isEmpty() || !match.sidebarServer.isEmpty();
        }
        emptySince = -1;
        gone = false;
        return !id.isEmpty() && otherServer(id);
    }

    private boolean otherServer(String id) {
        if (id.equals(match.sidebarServer)) {
            match.newServer = "";
            return false;
        }
        boolean announced = ChatLines.isGameServer(match.server);
        if (announced ? id.equals(ChatLines.shortServer(match.server)) : match.sidebarServer.isEmpty() && !id.equals(match.leftServer)) {
            match.sidebarServer = id; // where you should be
            return false;
        }
        if (match.sidebarServer.isEmpty() && id.equals(match.leftServer)) return false; // still the old sidebar
        // Twice in a row, since a sidebar can be caught half written.
        boolean twice = match.newServer.equals(id);
        match.newServer = id;
        return twice;
    }

    private void apply(Sidebar s) {
        Place p = s.place();
        if (p != Place.UNKNOWN) { // no sidebar for a moment says nothing about the mode
            match.mode = s.mode();
            match.duel = s.duel();
        }
        if (p == Place.PREGAME) { // the game's own sidebar doesn't say
            match.teamMode = s.teamMode();
            match.bedwars = s.bedwars();
            if (!s.map().isEmpty()) match.map = s.map();
        }
        if ((s.dream() || s.privateGame()) && (p == Place.PREGAME || p == Place.GAME)) services.session().doesNotCount();
        match.place = p;
        enter(p, s.mode());
    }

    private void enter(Place p, GameMode mode) {
        boolean left = p == Place.HUB && (lastKnown == Place.GAME || lastKnown == Place.PREGAME);
        if (p != Place.UNKNOWN) lastKnown = p;
        boolean started = p == Place.GAME && match.pregameHere && !match.gameHere;
        match.pregameHere |= p == Place.PREGAME;
        match.gameHere |= p == Place.GAME;
        if (p == Place.GAME) match.backIn();
        // Leaving a game or pregame for a hub: those players are gone. (Games this doesn't cover also read as "hub", so
        // a /who there is kept unless you came from one it does.)
        if (left) {
            match.forgetPlayers();
            services.hypixel().leaveLobby();
        }
        // Bed Wars says when it starts, to the second; the others are only seen to have.
        if (started && mode != GameMode.BEDWARS) {
            services.session().startClock(mode);
            autoplay.gameStarted();
        }
    }
}
