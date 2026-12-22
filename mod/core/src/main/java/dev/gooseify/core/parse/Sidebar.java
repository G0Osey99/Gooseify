package dev.gooseify.core.parse;

import dev.gooseify.core.stats.Bedwars;
import dev.gooseify.core.stats.Duels;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.util.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the sidebar scoreboard says. mode: also in that mode's lobby; Bed Wars anywhere else. serverId: from the date
 * line ("12/21/26 m181CJ"). teams: in the game. tiers: 1 to 3 from the next event, 0 if unknown. teamMode: more than
 * one player a team (known in the pregame lobby). foreign: a language this can't read. eventIn, gameTime: seconds, -1
 * if unknown. bedwars: the size, from a pregame lobby. map: its name, also from there, "" if unknown.
 */
public record Sidebar(Place place, GameMode mode, int duel, String serverId, int teams, int diamondTier, int emeraldTier,
        boolean teamMode, boolean foreign, List<Team> beds, String event, int eventIn, int gameTime, int bedwars,
        boolean dream, boolean privateGame, String map) {

    /** left: players still in, once the bed is gone. */
    public record Team(char letter, boolean bed, int left, boolean yours) {
        public boolean out() { return !bed && left <= 0; }
    }

    public static final Sidebar NONE = new Sidebar(Place.UNKNOWN, GameMode.BEDWARS, 0, "", 0, 0, 0, false, false, List.of(),
            "", -1, -1, 0, false, false, "");

    // Bed Wars' timetable: the next event says which tiers the generators are at, and how long the game has run.
    private record Event(String name, int at, int diamond, int emerald) {}

    private static final List<Event> EVENTS = List.of(new Event("Diamond II", 360, 1, 1), new Event("Emerald II", 720, 2, 1),
            new Event("Diamond III", 1080, 2, 2), new Event("Emerald III", 1440, 3, 2), new Event("Bed Gone", 1800, 3, 3),
            new Event("Sudden Death", 2400, 3, 3), new Event("Game End", 3000, 3, 3));

    private static final Pattern TEAM = Pattern.compile("^([A-Z]) (?:Red|Blue|Green|Yellow|Aqua|White|Pink|Gray): *(\\+|x|\\d+)?( +YOU)?");
    private static final Pattern EVENT = Pattern.compile("^ *([A-Za-z]+ [A-Za-z]+) in (\\d+):(\\d\\d)");
    private static final Pattern ID = Pattern.compile("^\\d\\d/\\d\\d/\\d\\d\\s+([A-Za-z0-9]+)");
    private static final Pattern ANY_TEAM = Pattern.compile("^[A-Z] ?[^:0-9]{2,16}: ?");
    private static final Pattern COUNTED = Pattern.compile("[^:]{3,16}: ?\\d+/(\\d+)");

    /** A line as compared: no colours, ticks and crosses as + and x, plain ASCII so split pieces join up. */
    public static String text(String line) {
        String s = Text.stripColors(line).replace("\u2713", "+").replace("\u2714", "+").replace("\u2717", "x").replace("\u2718", "x");
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); ++i) if (s.charAt(i) < 0x80) out.append(s.charAt(i));
        return out.toString();
    }

    /** lines and title as {@link #text} leaves them. */
    public static Sidebar read(List<String> lines, String title) {
        if (lines.isEmpty()) return NONE;
        var found = new Found();
        lines.forEach(found::take);
        return found.decide(title);
    }

    // What the lines had.
    private static final class Found {
        final List<Team> beds = new ArrayList<>();
        String serverId = "", event = "", modeLine = "", mapName = "";
        int teams, most, like, diamond, emerald, eventIn = -1, gameTime = -1;
        boolean anyTeam, players, map, left, opponent, clock, streaks, dream, privateGame;

        void take(String l) {
            team(l);
            dream |= l.contains("[D]");
            privateGame |= l.contains("[P]");
            if (ANY_TEAM.matcher(l).find() && l.length() > 1 && l.charAt(1) == ' ') ++like;
            Matcher counted = COUNTED.matcher(l);
            if (counted.matches()) most = Integer.parseInt(counted.group(1));
            Matcher id = ID.matcher(l);
            if (serverId.isEmpty() && id.find()) serverId = id.group(1);
            String s = Text.lower(l).stripLeading();
            if (s.startsWith("map: ")) mapName = l.strip().substring(5).strip();
            words(s);
            events(l, s);
        }

        private void team(String l) {
            Matcher m = TEAM.matcher(l);
            if (!m.find()) return;
            anyTeam = true;
            ++teams;
            String state = m.group(2);
            if (state == null) return;
            int count = Character.isDigit(state.charAt(0)) ? Integer.parseInt(state) : 0;
            beds.add(new Team(l.charAt(0), state.equals("+"), count, m.group(3) != null));
        }

        private void words(String s) {
            players |= s.startsWith("players: ");
            map |= s.startsWith("map: ");
            left |= s.startsWith("players left") || s.startsWith("teams left") || s.startsWith("next event");
            opponent |= s.startsWith("opponent");
            clock |= s.startsWith("time left");
            streaks |= s.startsWith("overall winstreak") || s.startsWith("mode winstreak");
            if (s.startsWith("mode: ")) modeLine = s.substring(6);
        }

        private void events(String line, String lower) {
            int before = 0; // when the event before this one was
            for (Event e : EVENTS) {
                if (lower.startsWith(Text.lower(e.name()) + " in")) {
                    diamond = e.diamond();
                    emerald = e.emerald();
                    Matcher m = EVENT.matcher(line);
                    if (m.find()) {
                        event = e.name();
                        eventIn = Integer.parseInt(m.group(2)) * 60 + Integer.parseInt(m.group(3));
                        // Further off than it can be: a private game with a timetable of its own.
                        if (eventIn <= e.at() - before) gameTime = e.at() - eventIn;
                    }
                }
                before = e.at();
            }
        }

        Sidebar decide(String title) {
            boolean bedwars = title.contains("BED WARS"), skywars = title.contains("SKYWARS") || title.contains("SKY WARS");
            int duel = Duels.typeFrom(modeLine);
            // A duel's title is DUELS or its type's ("SUMO"); its lines then say "Mode: Sumo Duel".
            boolean duels = title.contains("DUEL") || streaks || modeLine.contains("duel")
                    || (duel != 0 && (title.isEmpty() || Duels.typeFrom(title) != 0) && !bedwars && !skywars);
            if (duels) {
                Place place = players && map ? Place.PREGAME
                        : opponent || clock || anyTeam || !modeLine.isEmpty() ? Place.GAME : Place.HUB;
                return result(place, GameMode.DUELS, duel != 0 ? duel : Duels.typeFrom(title), false, false, 0);
            }
            if (skywars) {
                Place place = left ? Place.GAME : players && map ? Place.PREGAME : Place.HUB;
                return result(place, GameMode.SKYWARS, 0, false, false, 0);
            }
            return bedWars(bedwars, title.isEmpty());
        }

        private Sidebar bedWars(boolean bedwars, boolean untitled) {
            boolean ours = bedwars || untitled;
            Place place = ours && anyTeam ? Place.GAME : ours && players && map ? Place.PREGAME : Place.HUB;
            boolean teamMode = place == Place.PREGAME && (modeLine.isEmpty() ? most > 8 : !modeLine.contains("solo"));
            boolean foreign = bedwars && place == Place.HUB && !players && like >= 2;
            int size = place == Place.PREGAME ? Bedwars.modeFrom(modeLine) : 0;
            dream |= place == Place.PREGAME && !modeLine.isEmpty() && size == 0;
            return result(place, GameMode.BEDWARS, 0, teamMode, foreign, size);
        }

        private Sidebar result(Place place, GameMode mode, int duel, boolean teamMode, boolean foreign, int size) {
            return new Sidebar(place, mode, duel, serverId, teams, diamond, emerald, teamMode, foreign, List.copyOf(beds), event,
                    eventIn, gameTime, size, dream, privateGame, mapName);
        }
    }

    /** The first colour code of a team-formatted name, or 0. */
    public static char teamColor(String formatted) {
        for (int i = 0; i + 1 < formatted.length(); ++i) {
            if (formatted.charAt(i) != Text.SIGN) continue;
            char c = Character.toLowerCase(formatted.charAt(i + 1));
            if ((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')) return c;
        }
        return 0;
    }

    /** The team letter Hypixel puts before a name, or 0. */
    public static char teamLetter(String formatted) {
        String s = Text.stripColors(formatted);
        return s.length() >= 3 && s.charAt(0) >= 'A' && s.charAt(0) <= 'Z' && s.charAt(1) == ' ' ? s.charAt(0) : 0;
    }
}
