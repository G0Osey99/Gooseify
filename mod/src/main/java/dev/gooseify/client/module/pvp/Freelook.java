package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Key;
import dev.gooseify.client.util.Keys;

/** The camera turns around the player while the player keeps facing the same way. */
public final class Freelook extends Module {
    private final Key key = key("key", "Hold to look around", Keys.LMENU);

    private boolean looking;
    private int perspective;
    private float yaw, pitch;

    public Freelook() {
        super("freelook", "Freelook", "Look around in third person", Icons.ROTATE_3D, Category.VISUAL, false);
        keywords("perspective 360 camera f5");
        blockedOnHypixel("Hypixel doesn't allow freelook");
    }

    /**
     * Every frame, whether this is on or not, before the mouse is read. Module hooks stop the moment a module is
     * blocked, and this has to put the camera back when that happens in the middle of a press.
     */
    public void update() {
        boolean want = isOn() && key.down() && mc.screen == null && mc.player != null && active();
        if (want == looking) return;
        if (want) {
            perspective = mc.options.perspective;
            yaw = mc.player.yaw;
            pitch = mc.player.pitch;
            if (perspective == 0) mc.options.perspective = 1;
        } else {
            mc.options.perspective = perspective;
        }
        looking = want;
        mc.worldRenderer.onViewChanged();
    }

    public boolean looking() {
        return looking;
    }

    /** Takes mouse movement meant for the player. False when it isn't wanted here. */
    public boolean turn(float x, float y) {
        if (!looking || !active()) return false;
        yaw += x * 0.15f;
        pitch = Math.clamp(pitch - y * 0.15f, -90, 90);
        // Minecraft works out which chunks to draw again when the player turns, and the player hasn't.
        mc.worldRenderer.onViewChanged();
        return true;
    }

    public float yaw(float vanilla) {
        return looking ? yaw : vanilla;
    }

    public float pitch(float vanilla) {
        return looking ? pitch : vanilla;
    }
}
