package dev.gooseify.client.replay;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.util.math.Box;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Where everything was a moment ago. A replay has what reached whoever recorded it, when it reached them. Another player
 * saw them later than that, and where that player looked took time to come back. So through their eyes everything else has
 * to be drawn a little late, or they'd seem to aim beside whoever they hit.
 */
final class Trails {
    /** Ticks that are kept, the present one with them. */
    static final int KEPT = 16;
    /**
     * In milliseconds, on top of the ping: how much later than in the recording a player saw the others, and whoever
     * recorded it. Measured with three games on one server. The first is the server's: it passes moves on every other
     * tick. The recorder's own moves are written down when they were made, so theirs also have the way to the server and
     * the game's own smoothing ahead of them.
     */
    private static final int OTHERS = 80, RECORDER = 225;
    /** The ping of someone it isn't known of. Hypixel says 1 for everyone. */
    private static final int USUAL = 50, SLOWEST = 300;
    private static final int NUMBERS = 26;

    private static final class Trail {
        final double[][] places = new double[KEPT][NUMBERS];
        final double[] present = new double[NUMBERS];
        Box shape;
        int last, count;
    }

    private final Map<Entity, Trail> trails = new IdentityHashMap<>();
    private int tick;
    private boolean shown;
    private Entity through;
    private int recorderLate, othersLate;

    /** How many ticks later than in the recording a player saw another, by how long the server took to answer them. */
    static float late(int watcher, int recorder, boolean seesRecorder) {
        int late = ping(watcher) + (seesRecorder ? ping(recorder) + RECORDER : OTHERS);
        return Math.min(KEPT - 1, late / (float) Playback.TICK);
    }

    /** As it was, unless that's clearly wrong by now: everyone hops when it changes. */
    static int steady(int was, float late) {
        return Math.abs(late - was) < 0.8f ? was : Math.round(late);
    }

    private static int ping(int known) {
        return known <= 1 ? USUAL : Math.min(known, SLOWEST);
    }

    /** After each tick of the world. */
    void add(Iterable<Entity> entities) {
        tick++;
        for (Entity entity : entities) {
            if (entity == Minecraft.getInstance().player) continue;
            Trail trail = trails.computeIfAbsent(entity, each -> new Trail());
            read(entity, trail.places[tick % KEPT]);
            trail.count = Math.min(KEPT, trail.count + 1);
            trail.last = tick;
        }
        trails.values().removeIf(trail -> trail.last != tick);
    }

    /** After a jump, when where they were before says nothing. */
    void clear() {
        present();
        trails.clear();
    }

    /** Puts everything where the one who's watched saw it, until {@link #present}. */
    void show(Entity watched, Entity recorder, float recorderIs, float othersAre) {
        present();
        shown = true;
        recorderLate = watched == through ? steady(recorderLate, recorderIs) : Math.round(recorderIs);
        othersLate = watched == through ? steady(othersLate, othersAre) : Math.round(othersAre);
        through = watched;
        trails.forEach((entity, trail) -> {
            // What they ride goes with them.
            if (entity == watched || entity == watched.vehicle) return;
            read(entity, trail.present);
            trail.shape = entity.getShape();
            // On a horse the recorder is where the server says the horse is, like everyone else.
            int late = Math.min(entity == recorder && recorder.vehicle == null ? recorderLate : othersLate, trail.count - 1);
            write(entity, trail.places[Math.floorMod(tick - late, KEPT)]);
            entity.setShape(trail.shape.moved(entity.x - trail.present[0], entity.y - trail.present[1], entity.z - trail.present[2]));
        });
    }

    /** Puts everything back where it is. */
    void present() {
        if (!shown) return;
        shown = false;
        trails.forEach((entity, trail) -> {
            if (trail.shape == null) return;
            write(entity, trail.present);
            entity.setShape(trail.shape);
            trail.shape = null;
        });
    }

    /** What the game draws a body from. Being hurt isn't in it: that came just when the hit did. */
    private static void read(Entity e, double[] to) {
        to[0] = e.x;
        to[1] = e.y;
        to[2] = e.z;
        to[3] = e.prevX;
        to[4] = e.prevY;
        to[5] = e.prevZ;
        to[6] = e.lastX;
        to[7] = e.lastY;
        to[8] = e.lastZ;
        to[9] = e.yaw;
        to[10] = e.pitch;
        to[11] = e.lastYaw;
        to[12] = e.lastPitch;
        if (!(e instanceof LivingEntity living)) return;
        to[13] = living.bodyYaw;
        to[14] = living.lastBodyYaw;
        to[15] = living.headYaw;
        to[16] = living.lastHeadYaw;
        to[17] = living.walkAnimationSpeed;
        to[18] = living.lastWalkAnimationSpeed;
        to[19] = living.walkAnimationProgress;
        if (!(e instanceof PlayerEntity player)) return;
        to[20] = player.capeX;
        to[21] = player.capeY;
        to[22] = player.capeZ;
        to[23] = player.lastCapeX;
        to[24] = player.lastCapeY;
        to[25] = player.lastCapeZ;
    }

    private static void write(Entity e, double[] from) {
        e.x = from[0];
        e.y = from[1];
        e.z = from[2];
        e.prevX = from[3];
        e.prevY = from[4];
        e.prevZ = from[5];
        e.lastX = from[6];
        e.lastY = from[7];
        e.lastZ = from[8];
        e.yaw = (float) from[9];
        e.pitch = (float) from[10];
        e.lastYaw = (float) from[11];
        e.lastPitch = (float) from[12];
        if (!(e instanceof LivingEntity living)) return;
        living.bodyYaw = (float) from[13];
        living.lastBodyYaw = (float) from[14];
        living.headYaw = (float) from[15];
        living.lastHeadYaw = (float) from[16];
        living.walkAnimationSpeed = (float) from[17];
        living.lastWalkAnimationSpeed = (float) from[18];
        living.walkAnimationProgress = (float) from[19];
        if (!(e instanceof PlayerEntity player)) return;
        player.capeX = from[20];
        player.capeY = from[21];
        player.capeZ = from[22];
        player.lastCapeX = from[23];
        player.lastCapeY = from[24];
        player.lastCapeZ = from[25];
    }
}
