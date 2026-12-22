package dev.gooseify.core.stats;

/** Wins, losses and kills in SkyWars or a duel type. Winstreaks of -1: hidden, or the mode has none. */
public record GameRecord(int wins, int losses, int kills, int deaths, int winstreak, int bestWinstreak) {
    public static final GameRecord NONE = new GameRecord(0, 0, 0, 0, -1, -1);

    public double wlr() { return Ratios.of(wins, losses); }
    public double kdr() { return Ratios.of(kills, deaths); }
    public int games() { return wins + losses; }

    /** What happened since base. The winstreaks are the current ones: they aren't counted from a start. */
    public GameRecord since(GameRecord base) {
        return new GameRecord(wins - base.wins, losses - base.losses, kills - base.kills, deaths - base.deaths,
                winstreak, bestWinstreak);
    }
}
