package dev.gooseify.client.config;

import dev.gooseify.core.stats.GameMode;

import java.util.EnumMap;
import java.util.Map;

/**
 * Which profile goes with which game, and when to change to it: on the way into a game, and back on the way out. In
 * between it leaves the player alone, so one they pick by hand stays.
 */
final class ProfileSwitch {
    private final Map<GameMode, String> chosen = new EnumMap<>(GameMode.class);
    private GameMode in;
    /** The one a game brought, and the one it took the place of. Null while the player's own choice is in use. */
    private String brought, home;

    String chosen(GameMode game) {
        return chosen.get(game);
    }

    /** profile: null to stay as it is in that game. It counts from now on, also for the game being played. */
    void choose(GameMode game, String profile) {
        if (profile == null) chosen.remove(game);
        else chosen.put(game, profile);
        if (in == game) in = null;
    }

    boolean any() {
        return !chosen.isEmpty() || brought != null;
    }

    /** game: null for anywhere else. Returns the profile to change to, or null to stay. */
    String next(GameMode game, String current) {
        if (brought != null && !brought.equals(current)) brought = home = null;
        String wanted = game == null ? null : chosen.get(game);
        if (game == in && (game != null || brought == null)) return null;
        in = game;
        if (wanted == null) {
            String back = home;
            brought = home = null;
            return back;
        }
        if (wanted.equals(current)) return null;
        if (brought == null) home = current;
        brought = wanted;
        return wanted;
    }

    /** The profile to start with next time: a game's own is only for that game. */
    String lasting(String current) {
        return current.equals(brought) && home != null ? home : current;
    }

    void renamed(String from, String to) {
        chosen.replaceAll((game, profile) -> profile.equals(from) ? to : profile);
        if (from.equals(brought)) brought = to;
        if (from.equals(home)) home = to;
    }

    void deleted(String profile) {
        chosen.values().removeIf(profile::equals);
        if (profile.equals(home)) brought = home = null;
    }
}
