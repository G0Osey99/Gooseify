package dev.gooseify.client.module.hud;

import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/** Follows the player's hits for the combo and reach readouts, the hit marker and the hit sound. It only watches: nothing about an attack changes. */
public final class Hits {
    static final HitTracker TRACKER = new HitTracker();
    private static long connection;

    private Hits() {
    }

    private static boolean unwatched() {
        return !HudMods.COMBO.active() && !HudMods.REACH.active() && !PvpMods.HIT_MARKER.active() && !PvpMods.CUSTOM_SOUNDS.wantsHits();
    }

    /** The player is attacking this. */
    public static void attacked(Entity target) {
        if (unwatched() || !(target instanceof LivingEntity)) return;
        if (connection != Joined.at()) {
            connection = Joined.at();
            TRACKER.clear();
        }
        TRACKER.attacked(target.getNetworkId(), distance(target), System.currentTimeMillis());
    }

    /** The server says this was hurt. */
    public static void hurt(Entity entity) {
        if (unwatched()) return;
        if (entity == Minecraft.getInstance().player) TRACKER.selfHurt();
        else if (TRACKER.hurt(entity.getNetworkId(), System.currentTimeMillis())) {
            PvpMods.HIT_MARKER.hit();
            PvpMods.CUSTOM_SOUNDS.hit();
        }
    }

    /** From the eye to the hitbox along the look, the way the game itself picks what's in reach. */
    private static double distance(Entity target) {
        Entity player = Minecraft.getInstance().player;
        Vec3d eye = player.getEyePosition(1), look = player.getRotationVector(1);
        float margin = target.getPickRadius();
        Box box = target.getShape().grown(margin, margin, margin);
        return Sight.distance(new double[]{eye.x, eye.y, eye.z}, new double[]{look.x, look.y, look.z},
                new double[]{box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ});
    }
}
