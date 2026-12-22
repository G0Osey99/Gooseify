package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.hud.Place;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.setting.Toggle;

/** Holds the player's own sprint key for them. Minecraft still decides when sprinting is possible. */
public final class ToggleSprint extends HudModule {
    private final Toggle holdWorks = toggle("hold", "Holding still works", true).about("Hold the key instead of tapping it and it lets go as usual");
    private final Toggle onJoin = toggle("on-join", "On when you join", false).about("Otherwise it waits for the first tap");
    private final Toggle shown = toggle("show", "Show it on screen", true);

    private final Latch latch = new Latch();
    private String line;

    public ToggleSprint() {
        super("toggle-sprint", "Toggle sprint", "Tap once to keep sprinting", Icons.TOGGLE_RIGHT, Category.PVP, true, new Place(0, 2, 8, 8));
        keywords("run auto togglesprint");
        boxShownBy(shown);
        styled();
    }

    /** Whether Minecraft should treat the sprint key as held. */
    public boolean holding() {
        return latch.held() && active() && mc.screen == null;
    }

    @Override
    public void keyPressed(int code) {
        if (code != 0 && code == mc.options.sprintKey.getKeyCode()) latch.press(System.currentTimeMillis());
    }

    @Override
    public void tick() {
        latch.watch(mc.options.sprintKey.isPressed(), System.currentTimeMillis(), holdWorks.on());
    }

    @Override
    public void worldChanged() {
        if (onJoin.on()) latch.set(true);
    }

    @Override
    protected void onDisable() {
        latch.set(false);
    }

    private String state() {
        if (PvpMods.TOGGLE_SNEAK.holding()) return "Sneaking (toggled)";
        if (latch.held()) return "Sprinting (toggled)";
        if (!mc.player.isSprinting()) return null;
        return mc.options.sprintKey.isPressed() ? "Sprinting (key held)" : "Sprinting";
    }

    @Override
    public boolean layout(Canvas c, boolean sample) {
        line = sample ? "Sprinting (toggled)" : shown.on() ? state() : null;
        if (line == null) return false;
        width = TextHud.PADDING * 2 + c.width(line, TextHud.SIZE, style().weight());
        height = TextHud.HEIGHT;
        return true;
    }

    @Override
    public void draw(Canvas c, boolean sample) {
        style().panel(c, 0, 0, width, height);
        style().write(c, line, TextHud.PADDING, height / 2, TextHud.SIZE, style().text.argb());
    }
}
