package dev.gooseify.core.stats;

/**
 * stars: the level; its fraction is the progress to the next. shown: the same as Hypixel writes it, colours and emblem
 * included, or "".
 */
public record SkyWars(double stars, GameRecord all, String shown) {
    public static final SkyWars NONE = new SkyWars(0, GameRecord.NONE, "");

    /** Hypixel's own text, or plain grey if it sent none. */
    public String levelText() {
        return shown.isEmpty() ? "\u00a77[" + (int) stars + "\u272f]" : shown;
    }

    /** The level from skywars_experience: what each of the first costs, then 5,000 each. */
    public static double level(long xp) {
        int[] early = {0, 10, 25, 50, 75, 100, 250, 500, 750, 1000, 1250, 1500, 1750, 2000, 2500, 3000, 3500, 4000, 4500};
        long rest = Math.max(xp, 0);
        double level = 0;
        for (int cost : early) {
            if (rest < cost) return level + (double) rest / cost;
            rest -= cost;
            level += 1;
        }
        return level + rest / 5000.0;
    }
}
