package dev.gooseify.core.game;

import dev.gooseify.core.stats.PlayerStats;

/**
 * A player of your lobby or game. stats carry your note as the first tag. teamColor, teamLetter: 0 if not given out.
 * ping: -1 unknown. out: died with their bed gone. away: in the game but not in the tab list. respawnIn: seconds, 0 if
 * not waiting. timesBefore: games together before this one.
 */
public record LobbyRow(PlayerStats stats, char teamColor, char teamLetter, int ping, boolean self, boolean inParty,
        boolean out, boolean away, int respawnIn, int timesBefore) {
    public String name() { return stats.name(); }
}
