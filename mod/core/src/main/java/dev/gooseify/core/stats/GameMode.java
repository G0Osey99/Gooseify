package dev.gooseify.core.stats;

public enum GameMode {
    BEDWARS("Bed Wars", "bedwars", "FKDR"),
    SKYWARS("SkyWars", "skywars", "KDR"),
    DUELS("Duels", "duels", "WLR");

    private final String title, id, ratio;

    GameMode(String title, String id, String ratio) {
        this.title = title;
        this.id = id;
        this.ratio = ratio;
    }

    public String title() { return title; }
    /** As saved in files. */
    public String id() { return id; }
    /** The ratio that says most in it. */
    public String ratioName() { return ratio; }

    /** Bed Wars for anything unknown. */
    public static GameMode fromId(String id) {
        for (GameMode m : values()) if (m.id.equals(id)) return m;
        return BEDWARS;
    }
}
