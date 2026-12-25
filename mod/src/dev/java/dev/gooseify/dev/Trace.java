package dev.gooseify.dev;

import dev.gooseify.client.replay.Playback;
import dev.gooseify.dev.mixin.MinecraftInvoker;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Writes down where every frame was drawn from, and when: by the clock of the recording while one is running, and of the
 * replay while one is on. So a replay can be laid over the game it is of.
 */
final class Trace {
    private static StringBuilder lines;
    private static String name;
    private static double before;
    private static boolean swaying;
    private static long lastFrame;
    private static double swayed;

    private Trace() {
    }

    static void start(String to) {
        name = to;
        lines = new StringBuilder("time,x,y,z,yaw,pitch,bob,sway\n");
        before = -1;
    }

    static void end() {
        Path file = Path.of(System.getProperty("gooseify.shots")).resolve(name + ".csv");
        try {
            Files.writeString(file, lines);
        } catch (IOException e) {
            Harness.say("CHECK FAILED: " + e);
        }
        Harness.say("TRACE " + name + " " + lines.chars().filter(c -> c == '\n').count() + " frames");
        lines = null;
    }

    /** The mouse going from side to side like someone fighting does, with a flick now and then. */
    static void sway(boolean on) {
        swaying = on;
        swayed = 0;
        lastFrame = System.nanoTime();
    }

    static void frame(Minecraft mc) {
        if (mc.player == null) return;
        if (lines != null) {
            double now = clock();
            float part = ((MinecraftInvoker) mc).dev$timer().partialTick;
            var p = mc.player;
            // In a replay this frame's own time, and in the game when the last one ended, which is when this one began.
            double at = Playback.on() ? now : before;
            if (at >= 0) lines.append(String.format(Locale.ROOT, "%.3f,%.5f,%.5f,%.5f,%.4f,%.4f,%.5f,%.4f%n", at, p.prevX + (p.x - p.prevX) * part, p.prevY + (p.y - p.prevY) * part,
                    p.prevZ + (p.z - p.prevZ) * part, p.lastYaw + (p.yaw - p.lastYaw) * part, p.lastPitch + (p.pitch - p.lastPitch) * part, p.lastBob + (p.bob - p.lastBob) * part, p.yaw - p.lastEasedYaw - (p.easedYaw - p.lastEasedYaw) * part));
            before = now;
        }
        if (!swaying) return;
        double seconds = (System.nanoTime() - lastFrame) / 1e9;
        double wanted = 50 * Math.sin(seconds * 5) + 25 * Math.tanh(12 * Math.sin(seconds * 2.3));
        double by = wanted - swayed;
        swayed = wanted;
        mc.player.yaw += (float) by;
        mc.player.lastYaw += (float) by;
        float down = (float) (by * 0.2);
        mc.player.pitch += down;
        mc.player.lastPitch += down;
    }

    private static double clock() {
        try {
            if (Playback.on()) {
                Field time = Playback.class.getDeclaredField("time");
                time.setAccessible(true);
                return time.getDouble(Playback.now());
            }
            Field current = Class.forName("dev.gooseify.client.replay.Recorder").getDeclaredField("current");
            current.setAccessible(true);
            Object recording = current.get(null);
            if (recording == null) return -1;
            Field from = recording.getClass().getDeclaredField("from");
            from.setAccessible(true);
            return (System.nanoTime() - from.getLong(recording)) / 1e6;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
