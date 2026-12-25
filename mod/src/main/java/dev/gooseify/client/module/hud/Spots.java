package dev.gooseify.client.module.hud;

import dev.gooseify.client.hud.Place;

/**
 * Where each HUD starts out, together in one place because they mustn't overlap: not each other, the hotbar, the chat
 * or the player's own body. SpotsTest checks that with the usual size of each.
 */
public final class Spots {
    /** Left, top and right margins. */
    public static final float EDGE = 8;
    /** From one small readout to the one under it. */
    private static final float STEP = 26;
    /** Beside the session panel and the scoreboard on the right. */
    private static final float SECOND_COLUMN = 310;
    /** Above the game panel in the bottom right. */
    private static final float ABOVE_GAME = 126;

    private Spots() {
    }

    // Along the top left, over the player table.
    static Place fps() {
        return new Place(0, 0, EDGE, EDGE);
    }

    static Place cps() {
        return new Place(0, 0, 90, EDGE);
    }

    static Place ping() {
        return new Place(0, 0, 186, EDGE);
    }

    public static Place replay() {
        return new Place(0, 0, 256, EDGE);
    }

    public static Place playerTable() {
        return new Place(0, 0, EDGE, EDGE + STEP);
    }

    /** Only in lobbies, where there is no player table. */
    public static Place quests() {
        return playerTable();
    }

    // The middle, top and bottom. The hotbar reaches 273 units either side at the largest interface size.
    static Place bossBar() {
        return new Place(1, 0, 0, 4);
    }

    /** Right under a boss bar, since it's the one to keep an eye on. */
    public static Place heightLimit() {
        return new Place(1, 0, 0, 38);
    }

    static Place direction() {
        return new Place(1, 0, 0, 64);
    }

    /** Right of the player table, over the crosshair, and growing down. */
    public static Place killFeed() {
        return new Place(0, 0, 530, 94);
    }

    static Place armour() {
        return new Place(1, 2, 316, EDGE);
    }

    /** Above the armour, and growing up from there. */
    static Place effects() {
        return new Place(1, 2, 316, 150);
    }

    /** Under the chat, and left of the item count. */
    public static Place resources() {
        return new Place(0, 2, EDGE, 29);
    }

    /** Between the armour and the game panel. */
    public static Place upgrades() {
        return new Place(2, 2, 190, EDGE);
    }

    static Place heldCount() {
        return new Place(1, 2, -312, EDGE);
    }

    // The top right.
    public static Place sessionStats() {
        return new Place(2, 0, EDGE, EDGE);
    }

    /** Over the session stats, the one overlap there is: they come and go. */
    public static Place alerts() {
        return new Place(2, 0, 12, 12);
    }

    static Place coordinates() {
        return new Place(2, 0, 272, EDGE);
    }

    static Place clock() {
        return new Place(2, 0, SECOND_COLUMN, 90);
    }

    static Place session() {
        return new Place(2, 0, SECOND_COLUMN, 90 + STEP);
    }

    static Place server() {
        return new Place(2, 0, SECOND_COLUMN, 90 + STEP * 2);
    }

    static Place memory() {
        return new Place(2, 0, SECOND_COLUMN, 90 + STEP * 3);
    }

    static Place pack() {
        return new Place(2, 0, SECOND_COLUMN, 90 + STEP * 4);
    }

    /** Under the small readouts of the second column. */
    public static Place teammates() {
        return new Place(2, 0, SECOND_COLUMN, 90 + STEP * 5 + 4);
    }

    /** A few pixels lower than vanilla's, so the longest list still fits between the session stats and the keys. */
    static Place scoreboard() {
        return new Place(2, 1, 2, -34);
    }

    // The bottom right.
    public static Place game() {
        return new Place(2, 2, EDGE, EDGE);
    }

    static Place keystrokes() {
        return new Place(2, 2, EDGE, ABOVE_GAME);
    }

    static Place combo() {
        return new Place(2, 2, 112, ABOVE_GAME + STEP * 2);
    }

    static Place reach() {
        return new Place(2, 2, 112, ABOVE_GAME + STEP);
    }

    static Place speed() {
        return new Place(2, 2, 112, ABOVE_GAME);
    }
}
