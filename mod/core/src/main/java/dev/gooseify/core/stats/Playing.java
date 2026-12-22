package dev.gooseify.core.stats;

/**
 * What is being played, and so which of a player's figures to show. duel: the duel type ({@link Duels}).
 * bedwars: the size of a Bed Wars game ({@link Bedwars#modeName}), when its own figures are wanted; 0: overall.
 */
public record Playing(GameMode mode, int duel, int bedwars) {
    public static final Playing OVERALL = new Playing(GameMode.BEDWARS, 0, 0);

    /** "Bed Wars", "SkyWars", "Bridge Duels", "Duels". */
    public String title() {
        if (mode == GameMode.BEDWARS && bedwars > 0) return mode.title() + " " + Bedwars.modeName(bedwars);
        return mode == GameMode.DUELS && duel > 0 ? Duels.name(duel) + " Duels" : mode.title();
    }
}
