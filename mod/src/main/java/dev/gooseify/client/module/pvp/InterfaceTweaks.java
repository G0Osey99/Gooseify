package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Toggle;

public final class InterfaceTweaks extends Module {
    /** Milliseconds between one container closing and the next opening for them to count as one move. */
    private static final long SAME_MOVE = 400;
    private static final long CONFIRM = 3000;

    private final Toggle achievements = toggle("achievements", "Hide achievement popups", true);
    private final Toggle cursor = toggle("cursor", "Keep the cursor in place", false).about("When one menu opens straight after another");
    private final Toggle disconnect = toggle("disconnect", "Confirm before disconnecting", false).about("Click Disconnect twice to leave a server");
    private final Toggle itemName = toggle("item-name", "Hide the held item's name", false).about("The text above the hotbar when you change items");

    private long lockedAt, askedAt;

    public InterfaceTweaks() {
        super("interface", "Interface tweaks", "Small things in menus", Icons.PANELS_TOP_LEFT, Category.UTILITY, true);
        keywords("achievement toast mouse cursor disconnect tooltip inventory");
    }

    public boolean hidesAchievements() {
        return active() && achievements.on();
    }

    public boolean hidesItemName() {
        return active() && itemName.on();
    }

    /** The game took the cursor, because the last screen closed. */
    public void cursorTaken() {
        lockedAt = System.currentTimeMillis();
    }

    /** Whether to leave the cursor where the last screen had it, instead of in the middle. */
    public boolean keepsCursor() {
        return active() && cursor.on() && System.currentTimeMillis() - lockedAt < SAME_MOVE;
    }

    /** True the first time, when the player should be asked to click again. */
    public boolean asksToDisconnect() {
        if (!active() || !disconnect.on() || mc.isIntegratedServerRunning()) return false;
        long now = System.currentTimeMillis();
        boolean ask = now - askedAt > CONFIRM;
        askedAt = ask ? now : 0;
        return ask;
    }
}
