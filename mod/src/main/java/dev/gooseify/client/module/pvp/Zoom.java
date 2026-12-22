package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.setting.Key;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.util.Keys;

public final class Zoom extends Module {
    private final Key key = key("key", "Hold to zoom", Keys.C);
    private final Slider amount = slider("amount", "Zoom", 4, 1.5, 10, 0.5).unit("x");
    private final Toggle scroll = toggle("scroll", "Scroll to zoom further", true).about("The next zoom starts at the usual amount again");
    private final Toggle smooth = toggle("smooth", "Ease in and out", true);
    private final Toggle slower = toggle("slower", "Slower mouse", true).about("Aiming feels the same as without the zoom");
    private final Toggle cinematic = toggle("cinematic", "Cinematic camera", false).about("The camera drifts smoothly behind your mouse");

    private final ZoomCurve curve = new ZoomCurve();
    private boolean held;
    private double level;
    private long last;

    public Zoom() {
        super("zoom", "Zoom", "Hold a key to see further", Icons.ZOOM_IN, Category.VISUAL, true);
        keywords("optifine magnify scope fov");
    }

    @Override
    public void frame(float tickDelta) {
        boolean holding = key.down() && mc.screen == null;
        if (holding && !held) level = amount.get();
        held = holding;
        long now = System.nanoTime();
        advance(held ? level : 1, Math.min((now - last) / 1e9, 0.25), smooth.on() && !Modules.GENERAL.reduceMotion.on());
        last = now;
    }

    @Override
    protected void onDisable() {
        held = false;
        advance(1, 0, false);
    }

    private void advance(double target, double seconds, boolean ease) {
        double before = curve.now();
        curve.advance(target, seconds, ease);
        // Minecraft picks the chunks to draw when the player moves or turns, and would leave gaps on the way out.
        if (curve.now() != before && mc.worldRenderer != null) mc.worldRenderer.onViewChanged();
    }

    public float fov(float vanilla) {
        return curve.now() == 1 || !active() ? vanilla : vanilla / (float) curve.now();
    }

    /** What to multiply mouse movement by. */
    public float mouse() {
        return curve.now() == 1 || !active() || !slower.on() ? 1 : 1 / (float) curve.now();
    }

    public boolean cinematic() {
        return held && active() && cinematic.on();
    }

    /** True if the wheel changed the zoom, so it shouldn't change the hotbar slot too. */
    public boolean scrolled(int amount) {
        if (!held || !active() || !scroll.on() || amount == 0) return false;
        level = ZoomCurve.scrolled(level, amount > 0 ? 1 : -1);
        return true;
    }
}
