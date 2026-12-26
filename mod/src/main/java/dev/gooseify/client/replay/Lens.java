package dev.gooseify.client.replay;

import dev.gooseify.client.mixin.replay.PlayerEntityAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.ArmorStandEntity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.HitResult;

import java.util.List;

/**
 * Where a replay is seen from. Minecraft can only look from an entity and only draws the hand of the player at the keys,
 * so the player at the keys is put where the camera is, with the arm and the item of whoever is being watched.
 */
public final class Lens {
    public enum Mode {
        /** Through someone's eyes. */
        EYES,
        /** Around someone, always looking at them. */
        AROUND,
        /** Flying freely. */
        FREE,
        /** Along the points the player set. */
        PATH
    }

    private static final Minecraft MC = Minecraft.getInstance();

    public Mode mode = Mode.EYES;
    /** The network id of who is being watched. */
    public int target;
    public double x, y, z;
    /** How far away it goes around someone, and how far it is with a wall in between. */
    private double distance = 5, away = distance;
    public float yaw, pitch;
    /** How wide it sees, in degrees from top to bottom: what the player set, and what it is, which a camera path can say too. */
    public float wide, fov;
    private float seen;
    /** In blocks a second. */
    public float speed;
    private double vx, vy, vz;

    Lens(int target) {
        this.target = target;
        fov = wide = Replays.VIEWING.fov.get() == 0 ? MC.options.fov : Replays.VIEWING.fov.asFloat();
        speed = Replays.VIEWING.speed.asFloat();
    }

    /** Null while they're out of sight. */
    public LivingEntity watched() {
        return MC.world != null && MC.world.getEntity(target) instanceof LivingEntity living && !living.removed ? living : null;
    }

    boolean throughEyes() {
        return mode == Mode.EYES && watched() != null;
    }

    public void watch(Entity entity, Mode how) {
        if (how == Mode.AROUND && mode != Mode.AROUND) pitch = Math.max(pitch, 15);
        away = distance;
        target = entity.getNetworkId();
        mode = how;
    }

    /** Stops following, right here. */
    public void free() {
        mode = Mode.FREE;
        vx = vy = vz = 0;
    }

    /** One each: 1, 0 or -1. Seconds since the last time. Only while it's free. */
    public void fly(int forward, int right, int up, float seconds) {
        if (mode != Mode.FREE) return;
        Vec3d ahead = ahead(), side = side();
        double length = Math.max(1, Math.sqrt(forward * forward + right * right + up * up)), pace = speed / length, ease = Math.min(1, seconds * 12);
        vx += ((ahead.x * forward + side.x * right) * pace - vx) * ease;
        vy += ((ahead.y * forward + up) * pace - vy) * ease;
        vz += ((ahead.z * forward + side.z * right) * pace - vz) * ease;
        x += vx * seconds;
        y += vy * seconds;
        z += vz * seconds;
    }

    /** In degrees. Someone's eyes and a path look where they look. */
    public void turn(float right, float down) {
        if (mode == Mode.PATH || throughEyes()) return;
        yaw += right;
        pitch = Math.clamp(pitch + down, -90, 90);
    }

    /** So many notches of the wheel, or a part of one. */
    public void wheel(float notches) {
        if (mode == Mode.AROUND) distance = Math.clamp(distance * Math.pow(0.87, notches), 1.5, 64);
        else if (mode == Mode.FREE) speed = (float) Math.clamp(speed * Math.pow(1.25, notches), 1, 200);
    }

    public CameraPath.Point point(int time) {
        return new CameraPath.Point(time, x, y, z, yaw, pitch, fov);
    }

    /** Works out where it is for this frame, and puts the player there. Known is where who is watched is and looks, if that's known better than from them. Seconds since the last frame. */
    void place(List<CameraPath.Point> path, double time, float partial, Sights.View known, float seconds) {
        LivingEntity watched = watched();
        fov = wide;
        if (mode == Mode.PATH) {
            CameraPath.Point at = CameraPath.at(path, time);
            if (at == null) free();
            else {
                x = at.x();
                y = at.y();
                z = at.z();
                yaw = at.yaw();
                pitch = at.pitch();
                fov = at.fov();
            }
        } else if (watched != null && (mode == Mode.EYES || mode == Mode.AROUND)) {
            x = watched.prevX + (watched.x - watched.prevX) * partial;
            y = watched.prevY + (watched.y - watched.prevY) * partial + watched.getEyeHeight();
            z = watched.prevZ + (watched.z - watched.prevZ) * partial;
            if (mode == Mode.EYES && known != null) {
                // Theirs goes on past a full turn. The hand's sway is worked out from the one that doesn't.
                yaw = watched.yaw + near(known.yaw() - watched.yaw);
                pitch = known.pitch();
                if (!Double.isNaN(known.x()) && watched.vehicle == null) {
                    x = known.x();
                    y = known.y() + watched.getEyeHeight();
                    z = known.z();
                }
            } else if (mode == Mode.EYES) {
                yaw = watched.lastYaw + near(watched.yaw - watched.lastYaw) * partial;
                pitch = watched.lastPitch + (watched.pitch - watched.lastPitch) * partial;
            } else {
                Vec3d ahead = ahead();
                double room = room(new Vec3d(x, y, z), ahead);
                // Nearer at once, or it would be in the wall for a moment. Back again gently.
                away = Math.min(room, away + (room - away) * Math.min(1, seconds * 8));
                x -= ahead.x * away;
                y -= ahead.y * away;
                z -= ahead.z * away;
            }
        }
        // The game only looks for what's in view again once the camera has moved or turned.
        if (fov != seen) MC.worldRenderer.onViewChanged();
        seen = fov;
        LocalClientPlayerEntity player = MC.player;
        player.noClip = true;
        player.setPositionAndAngles(x, y - player.getEyeHeight(), z, yaw, pitch);
        player.lastYaw = yaw;
        player.lastPitch = pitch;
    }

    /** Whether it goes around someone and is so close that it's in them. */
    boolean isInside(Entity entity) {
        return mode == Mode.AROUND && entity.getShape().grown(0.3, 0.2, 0.3).contains(new Vec3d(x, y, z));
    }

    /** How far back it can go from here before there's a block. A little beside it too, so none is cut open at the edge of the picture. */
    private double room(Vec3d from, Vec3d ahead) {
        double least = distance, beside = 0.15;
        for (int i = 0; i < 8; i++) {
            double dx = ((i & 1) * 2 - 1) * beside, dy = ((i >> 1 & 1) * 2 - 1) * beside, dz = ((i >> 2 & 1) * 2 - 1) * beside;
            Vec3d near = from.add(dx, dy, dz), far = near.add(-ahead.x * distance, -ahead.y * distance, -ahead.z * distance);
            HitResult hit = MC.world.rayTrace(near, far, false, true, false);
            if (hit != null) least = Math.min(least, near.distanceTo(hit.facePos));
        }
        return Math.max(0.3, least);
    }

    /** Once a tick: the arm, the item and the way they walk of whoever it looks through, or none of it. Known as for place. Glance is how their steps rocked the view, if that was written down. */
    void copy(Sights.View known, Glance glance) {
        LocalClientPlayerEntity player = MC.player;
        LivingEntity from = throughEyes() ? watched() : null;
        PlayerEntityAccessor using = (PlayerEntityAccessor) player;
        player.inventory.items[player.inventory.selectedSlot] = from == null ? null : from.getEquipment(0);
        player.lastBob = player.bob;
        player.lastTilt = player.tilt;
        player.lastWalkDistance = player.walkDistance;
        player.lastEasedYaw = player.easedYaw;
        player.lastEasedPitch = player.easedPitch;
        if (from == null) {
            using.gooseify$itemInUse(null);
            using.gooseify$itemUseTimer(0);
            player.armSwinging = false;
            player.attackAnimationProgress = player.lastAttackAnimationProgress = 0;
            player.damagedTimer = 0;
            player.bob = player.tilt = player.lastBob = player.lastTilt = 0;
            return;
        }
        PlayerEntityAccessor used = from instanceof PlayerEntity ? (PlayerEntityAccessor) from : null;
        using.gooseify$itemInUse(used == null ? null : used.gooseify$itemInUse());
        using.gooseify$itemUseTimer(used == null ? 0 : used.gooseify$itemUseTimer());
        player.armSwinging = from.armSwinging;
        player.armSwingingTicks = from.armSwingingTicks;
        player.attackAnimationProgress = from.attackAnimationProgress;
        player.lastAttackAnimationProgress = from.lastAttackAnimationProgress;
        player.damagedTimer = from.damagedTimer;
        player.damagedTime = from.damagedTime;
        player.damagedSwingDir = from.damagedSwingDir;
        // What Minecraft works out from its own player's speed. Of others it only knows where they are.
        double across = Math.hypot(from.x - from.prevX, from.z - from.prevZ), up = from.y - from.prevY;
        if (across > 4) across = 0;
        if (glance != null) {
            player.walkDistance = glance.walked();
            // After a jump to another time, or from someone else.
            if (Math.abs(player.walkDistance - player.lastWalkDistance) > 2) player.lastWalkDistance = player.walkDistance;
            player.bob = glance.bob();
            player.tilt = glance.tilt();
        } else {
            player.walkDistance += (float) (across * 0.6);
            player.bob += ((from.onGround ? (float) Math.min(0.1, across * 0.546) : 0) - player.bob) * 0.4f;
            player.tilt += ((from.onGround ? 0 : (float) Math.atan(-up * 0.2) * 15) - player.tilt) * 0.8f;
        }
        float yaw = known == null ? from.yaw : from.yaw + near(known.yaw() - from.yaw), pitch = known == null ? from.pitch : known.pitch();
        player.easedYaw = yaw - near(yaw - player.easedYaw) * 0.5f;
        player.lastEasedYaw = player.easedYaw - near(player.easedYaw - player.lastEasedYaw);
        player.easedPitch += (pitch - player.easedPitch) * 0.5f;
    }

    /** Who is under the mouse, or null. Across and down go from -1 to 1. */
    public LivingEntity under(float across, float down) {
        double tall = Math.tan(Math.toRadians(fov / 2)), wide = tall * MC.width / MC.height;
        Vec3d ahead = ahead(), side = side(), eye = new Vec3d(x, y, z);
        double sin = Math.sin(Math.toRadians(pitch)), cos = Math.cos(Math.toRadians(pitch)), turn = Math.toRadians(yaw);
        Vec3d up = new Vec3d(-Math.sin(turn) * sin, cos, Math.cos(turn) * sin);
        double a = across * wide, b = -down * tall, far = 300;
        Vec3d end = eye.add((ahead.x + side.x * a + up.x * b) * far, (ahead.y + up.y * b) * far, (ahead.z + side.z * a + up.z * b) * far);
        LivingEntity nearest = null;
        double least = Double.MAX_VALUE;
        for (Entity entity : MC.world.getEntities()) {
            if (entity == MC.player || !(entity instanceof LivingEntity living) || entity instanceof ArmorStandEntity || Playback.hides(entity)) continue;
            Box box = entity.getShape().grown(0.3, 0.3, 0.3);
            if (box.clip(eye, end) == null) continue;
            double away = eye.squaredDistanceTo(new Vec3d(entity.x, entity.y, entity.z));
            if (away >= least) continue;
            least = away;
            nearest = living;
        }
        return nearest;
    }

    private Vec3d ahead() {
        double turn = Math.toRadians(yaw), tip = Math.toRadians(pitch);
        return new Vec3d(-Math.sin(turn) * Math.cos(tip), -Math.sin(tip), Math.cos(turn) * Math.cos(tip));
    }

    private Vec3d side() {
        double turn = Math.toRadians(yaw);
        return new Vec3d(-Math.cos(turn), 0, -Math.sin(turn));
    }

    /** How far to the right of the camera something is, in blocks. To the left it's below 0. */
    double across(double dx, double dz) {
        Vec3d side = side();
        return dx * side.x + dz * side.z;
    }

    private static float near(float degrees) {
        return (float) Math.IEEEremainder(degrees, 360);
    }
}
