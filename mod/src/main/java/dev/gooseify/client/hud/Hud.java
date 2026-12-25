package dev.gooseify.client.hud;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.hypixel.HypixelMods;
import dev.gooseify.client.mixin.ToastGuiAccessor;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.module.hud.HudMods;
import dev.gooseify.client.module.pvp.PvpMods;
import dev.gooseify.client.replay.Playback;
import dev.gooseify.client.ui.HudEditor;
import dev.gooseify.client.ui.Notices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.Window;

/** Draws every HUD that's on, in one pass. */
public final class Hud {
    private Hud() {
    }

    /** Units to pixels: 1 at 1280 by 720 and growing with the window, in quarter steps so edges stay crisp. */
    public static float baseScale() {
        Minecraft mc = Minecraft.getInstance();
        float fit = Math.min(mc.width / 1280f, mc.height / 720f);
        return Math.max(0.75f, Math.round(fit * 4) / 4f);
    }

    public static float scale() {
        return baseScale() * Modules.GENERAL.hudScale.asFloat();
    }

    public static void render() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof HudEditor) return;
        if (mc.options.debugEnabled && Modules.GENERAL.hideWithDebug.on()) return;
        Canvas c = Canvas.get();
        c.begin();
        float scale = scale();
        c.push(0, 0, scale, 1);
        float screenW = c.width() / scale, screenH = c.height() / scale;
        PvpMods.WAYPOINTS.draw(c, screenW, screenH);
        // The others are about the player, who isn't in a replay.
        boolean replay = Playback.on();
        for (HudModule hud : Modules.huds()) {
            if (hud.active() && (!replay || hud == HudMods.SCOREBOARD || hud == HudMods.BOSS_BAR) && hud.layout(c, false)) drawAt(c, hud, screenW, screenH, false);
        }
        c.pop();
        c.end();
    }

    /** Draws a HUD that has been laid out, where the player put it. */
    public static void drawAt(Canvas c, HudModule hud, float screenW, float screenH, boolean sample) {
        c.push(hud.place.left(hud.width(), screenW), hud.place.top(hud.height(), screenH), hud.place.scale, 1);
        hud.draw(c, sample);
        c.pop();
    }

    /** Notices go above everything, screens included. */
    public static void renderNotices() {
        if (Notices.isEmpty()) return;
        Canvas c = Canvas.get();
        c.begin();
        float scale = scale();
        c.push(0, 0, scale, 1);
        Minecraft mc = Minecraft.getInstance();
        boolean achievement = ((ToastGuiAccessor) mc.toast).getStartTime() != 0;
        float corner = achievement ? 32 * new Window(mc).getScale() / scale + 12 : 0;
        Notices.draw(c, HypixelMods.ALERTS.place, c.width() / scale, c.height() / scale, corner);
        c.pop();
        c.end();
    }
}
