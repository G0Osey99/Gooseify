package dev.gooseify.core.stats;

/** Bed Wars figures, overall or for one size of game. winstreak -1: hidden. */
public record BedwarsRecord(int finals, int finalDeaths, int wins, int losses, int beds, int bedsLost, int winstreak) {
    public static final BedwarsRecord NONE = new BedwarsRecord(0, 0, 0, 0, 0, 0, -1);

    public double fkdr() { return Ratios.of(finals, finalDeaths); }
    public double wlr() { return Ratios.of(wins, losses); }
    public double bblr() { return Ratios.of(beds, bedsLost); }

    public BedwarsRecord withWinstreak(int streak) {
        return new BedwarsRecord(finals, finalDeaths, wins, losses, beds, bedsLost, streak);
    }
}
