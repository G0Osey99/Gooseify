package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Toggle;

/** Holds the player's own sneak key for them. Like the real key, it lets go when a screen opens. */
public final class ToggleSneak extends Module {
    private final Toggle holdWorks = toggle("hold", "Holding still works", true).about("Hold the key instead of tapping it and it lets go as usual");

    private final Latch latch = new Latch();

    public ToggleSneak() {
        super("toggle-sneak", "Toggle sneak", "Tap once to keep sneaking", Icons.TOGGLE_RIGHT, Category.PVP, false);
        keywords("crouch shift togglesneak");
        blockedOnHypixel("Hypixel hasn't said toggle sneak is allowed");
    }

    /** Whether Minecraft should treat the sneak key as held. */
    public boolean holding() {
        if (blockedHere()) latch.set(false);
        return latch.held() && active() && mc.screen == null;
    }

    @Override
    public void keyPressed(int code) {
        if (code != 0 && code == mc.options.sneakKey.getKeyCode()) latch.press(System.currentTimeMillis());
    }

    @Override
    public void tick() {
        if (mc.screen != null) latch.set(false);
        latch.watch(mc.options.sneakKey.isPressed(), System.currentTimeMillis(), holdWorks.on());
    }

    @Override
    public void worldChanged() {
        latch.set(false);
    }

    @Override
    protected void onDisable() {
        latch.set(false);
    }
}
