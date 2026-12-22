package dev.gooseify.core.data;

import dev.gooseify.core.stats.PlayerStats;
import java.util.List;

/**
 * Session Stats. While not ready, only status says anything. status: why not ready, or the last error. seconds: session
 * length. updatedAgo: seconds since the last refresh, -1 if none. live: in a game, counting from chat. overall: the
 * latest from Hypixel. delta: this session only (winstreaks are the current ones). time: finished games by mode
 * (GameMode's order). uncounted: a Dream or private game, which Hypixel doesn't count.
 */
public record SessionView(boolean ready, String status, long seconds, long updatedAgo, boolean live, PlayerStats overall,
        PlayerStats delta, List<GameTime> time, boolean uncounted) {
    public record GameTime(int games, long seconds) {
        public static final GameTime NONE = new GameTime(0, 0);

        public long average() { return games != 0 ? seconds / games : 0; }

        GameTime plus(int moreGames, long moreSeconds) { return new GameTime(games + moreGames, seconds + moreSeconds); }
    }
}
