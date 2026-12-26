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
    static final int KEPT = 24;
    /**
     * In milliseconds, on top of the ping: how much later than in the recording a player saw the others, and whoever
     * recorded it. Measured with three games on one server. The first is the server's: it passes moves on every other
     * tick. The recorder's own moves are written down when they were made, so theirs also have the way to the server and
     * the game's own smoothing ahead of them.
     */
    private static final int OTHERS = 80, RECORDER = 225;
    /** The ping of someone it isn't known of. Hypixel says 1 for everyone. */
    private static final int USUAL = 50, SLOWEST = 300;
    private static final int NUMBERS = 26, FIRST_ANGLE = 9, LAST_ANGLE = 16;
    /** In ticks a tick. */
    private static final float GLIDE = 0.04f;
    /** In blocks. Whoever goes that far in a tick wasn't seen on the way. */
    private static final double JUMP = 4;

    private static final class Trail {
        final double[][] places = new double[KEPT][NUMBERS];
        final double[] present = new double[NUMBERS];
        Box shape;
        int last, count;
    }

    private final Map<Entity, Trail> trails = new IdentityHashMap<>();
    private final double[] between = new double[NUMBERS];
    private int tick;
    private boolean shown;
    private Entity through, recorder;
    /** In ticks: now, and where that's going. */
    private float recorderLate, othersLate, recorderIs, othersAre;

    /** How many ticks later than in the recording a player saw another, by how long the server took to answer them. */
    static float late(int watcher, int recorder, boolean seesRecorder) {
        int late = ping(watcher) + (seesRecorder ? ping(recorder) + RECORDER : OTHERS);
        return Math.min(KEPT - 1, late / (float) Playback.TICK);
    }

    /** A little on from what it was, once a tick. Everyone would hop if it changed at once. */
    static float glide(float was, float late) {
        return was + Math.clamp(late - was, -GLIDE, GLIDE);
    }

    private static int ping(int known) {
        return known <= 1 ? USUAL : Math.min(known, SLOWEST);
    }

    /** After each tick of the world. */
    void add(Iterable<Entity> entities) {
        tick++;
        recorderLate = glide(recorderLate, recorderIs);
        othersLate = glide(othersLate, othersAre);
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
        this.recorderIs = recorderIs = Math.max(0, recorderIs);
        this.othersAre = othersAre = Math.max(0, othersAre);
        if (watched != through) {
            recorderLate = recorderIs;
            othersLate = othersAre;
        }
        through = watched;
        this.recorder = recorder;
        trails.forEach((entity, trail) -> {
            // What they ride goes with them.
            if (entity == watched || entity == watched.vehicle) return;
            read(entity, trail.present);
            trail.shape = entity.getShape();
            write(entity, at(trail, late(entity)));
            entity.setShape(trail.shape.moved(entity.x - trail.present[0], entity.y - trail.present[1], entity.z - trail.present[2]));
        });
    }

    /** The middle of someone's body as the one who's watched will see it, so many ticks from now. That's in the past already, if they see it late enough. */
    Aims.Target seen(Entity entity, int ahead) {
        Trail trail = trails.get(entity);
        if (trail == null) return null;
        float late = late(entity) - ahead;
        // A tick is drawn from where they were before it.
        double[] at = at(trail, Math.max(0, late));
        int from = late < 0 ? 0 : 3;
        double wide = entity.width / 2 * 0.7, tall = entity.height;
        return new Aims.Target(at[from] - wide, at[from + 1] + tall * 0.1, at[from + 2] - wide, at[from] + wide, at[from + 1] + tall * 0.95, at[from + 2] + wide);
    }

    private float late(Entity entity) {
        return isRecorder(entity, recorder) ? recorderLate : othersLate;
    }

    /** On a horse the recorder is where the server says the horse is, like everyone else. */
    static boolean isRecorder(Entity entity, Entity recorder) {
        return entity == recorder && entity.vehicle == null;
    }

    /** As {@link #read} has it, so many ticks ago, or null if nobody knows. Only until the next one is asked for. */
    double[] ago(Entity entity, float late) {
        Trail trail = trails.get(entity);
        return trail == null ? null : at(trail, Math.max(0, late));
    }

    /** What it was so many ticks ago, or as long ago as it's known. */
    private double[] at(Trail trail, float late) {
        late = Math.min(late, trail.count - 1);
        int ago = (int) late;
        double part = late - ago;
        double[] after = trail.places[Math.floorMod(tick - ago, KEPT)];
        if (part == 0) return after;
        double[] before = trail.places[Math.floorMod(tick - ago - 1, KEPT)];
        if (Math.abs(before[0] - after[0]) + Math.abs(before[1] - after[1]) + Math.abs(before[2] - after[2]) > JUMP) return after;
        for (int i = 0; i < NUMBERS; i++) {
            double back = before[i] - after[i];
            between[i] = after[i] + part * (i >= FIRST_ANGLE && i <= LAST_ANGLE ? Math.IEEEremainder(back, 360) : back);
        }
        return between;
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
