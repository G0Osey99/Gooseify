package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.util.GameText;
import net.minecraft.client.gui.BossBar;
import net.minecraft.client.gui.GuiElement;

/** The boss's name and health, which servers also use for messages. Drawn from the player's own resource pack. */
public final class BossBars extends HudModule {
    private static final float PIXEL = 2;
    private static final int LONG = 182, THICK = 5, TEXT = 10;

    private final Toggle shown = toggle("show", "Show it on screen", true).about("Turned off, there is no boss bar at all");
    private final Toggle bar = toggle("bar", "Bar", true).about("Off leaves only the text").when(shown::on);

    private String name = "";
    private float health;
    private int nameWidth;

    public BossBars() {
        super("boss-bar", "Boss bar", "Move it, or hide the bar", Icons.CROWN, Category.HUD, true, Spots.bossBar());
        keywords("bossbar wither dragon health hide");
        boxShownBy(shown);
    }

    @Override
    public boolean layout(Canvas c, boolean sample) {
        if (!sample && !shown.on()) return false;
        if (BossBar.name != null && BossBar.timer > 0) {
            name = BossBar.name;
            health = Math.clamp(BossBar.health, 0, 1);
        } else if (sample) {
            name = "\u00a7e\u00a7lPlaying \u00a7f\u00a7lBED WARS \u00a7e\u00a7lon \u00a7a\u00a7lmc.hypixel.net";
            health = 0.7f;
        } else {
            return false;
        }
        nameWidth = mc.textRenderer.getWidth(name);
        width = (bar.on() ? Math.max(LONG, nameWidth) : nameWidth) * PIXEL;
        height = (bar.on() ? TEXT + THICK : TEXT - 1) * PIXEL;
        return true;
    }

    @Override
    public void draw(Canvas c, boolean sample) {
        if (bar.on()) {
            float x = (width - LONG * PIXEL) / 2, y = TEXT * PIXEL;
            strip(c, x, y, LONG, 74);
            int full = (int) (health * LONG);
            if (full > 0) strip(c, x, y, full, 79);
        }
        GameText.draw(c, 0, 0, PIXEL, font -> font.draw(name, (width / PIXEL - nameWidth) / 2, 0, 0xFFFFFFFF, true));
    }

    private static void strip(Canvas c, float x, float y, int length, int v) {
        c.picture(GuiElement.ICONS_LOCATION, x, y, length * PIXEL, THICK * PIXEL, 0, v / 256f, length / 256f, (v + THICK) / 256f, 0, 0xFFFFFFFF);
    }
}
