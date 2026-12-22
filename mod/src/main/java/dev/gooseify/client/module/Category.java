package dev.gooseify.client.module;

public enum Category {
    HUD("HUD"),
    PVP("PvP"),
    VISUAL("Visual"),
    HYPIXEL("Hypixel"),
    UTILITY("Utility");

    private final String label;

    Category(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}
