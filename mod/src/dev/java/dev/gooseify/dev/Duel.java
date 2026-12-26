package dev.gooseify.dev;

import dev.gooseify.client.replay.Playback;
import dev.gooseify.dev.mixin.MinecraftInvoker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.options.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Random;

/**
 * Fights another player the way a good one would: strafes, and keeps the crosshair on them as this game draws them. Then a
 * replay of it can say how far from its target the crosshair is, seen through the same eyes.
 */
final class Duel {
    private static String with;
    private static Random random;
    private static int side, until, ticks;
    private static StringBuilder lines;
    private static String name;

    private Duel() {
    }

    static void start(Minecraft mc, String against) {
        if (against.equals("off")) {
            with = null;
            for (KeyBinding key : new KeyBinding[]{mc.options.leftKey, mc.options.rightKey, mc.options.forwardKey}) KeyBinding.set(key.getKeyCode(), false);
            return;
        }
        with = against;
        random = new Random(against.hashCode());
    }

    static void tick(Minecraft mc) {
        Entity other = with == null ? null : named(mc, with);
        if (other == null || mc.screen != null) return;
        mc.focused = true;
        if (++ticks >= until) {
            until = ticks + 8 + random.nextInt(18);
            side = random.nextInt(5) == 0 ? 0 : side > 0 ? -1 : 1;
        }
        KeyBinding.set(mc.options.leftKey.getKeyCode(), side < 0);
        KeyBinding.set(mc.options.rightKey.getKeyCode(), side > 0);
        KeyBinding.set(mc.options.forwardKey.getKeyCode(), Math.hypot(other.x - mc.player.x, other.z - mc.player.z) > 2.6);
        if (ticks % 3 == 0) KeyBinding.click(mc.options.attackKey.getKeyCode());
    }

    static void frame(Minecraft mc) {
        if (lines != null) watch(mc);
        Entity other = with == null || mc.player == null || mc.world == null ? null : named(mc, with);
        if (other == null) return;
        float part = ((MinecraftInvoker) mc).dev$timer().partialTick;
        double dx = at(other.prevX, other.x, part) - at(mc.player.prevX, mc.player.x, part), dz = at(other.prevZ, other.z, part) - at(mc.player.prevZ, mc.player.z, part),
                dy = at(other.prevY, other.y, part) + 1.1 - at(mc.player.prevY, mc.player.y, part) - mc.player.getEyeHeight();
        float yaw = mc.player.yaw + (float) Math.IEEEremainder(Math.toDegrees(Math.atan2(-dx, dz)) - mc.player.yaw, 360), pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        mc.player.lastYaw += yaw - mc.player.yaw;
        mc.player.lastPitch += pitch - mc.player.pitch;
        mc.player.yaw = yaw;
        mc.player.pitch = pitch;
    }

    /** Where the camera of a replay is and looks, and where another player is drawn, until "end". */
    static void aim(String to, String at) {
        if (to.equals("end")) {
            try {
                Files.writeString(Path.of(System.getProperty("gooseify.shots")).resolve(name + ".csv"), lines);
            } catch (IOException e) {
                Harness.say("CHECK FAILED: " + e);
            }
            lines = null;
            return;
        }
        name = to;
        target = at;
        lines = new StringBuilder("time,x,y,z,yaw,pitch,tx,ty,tz,hurt,swing\n");
    }

    private static String target;

    private static void watch(Minecraft mc) {
        if (mc.player == null || !(named(mc, target) instanceof LivingEntity other)) return;
        float part = ((MinecraftInvoker) mc).dev$timer().partialTick;
        double x, y, z;
        float yaw, pitch;
        long time;
        if (Playback.on()) {
            var lens = Playback.now().lens;
            x = lens.x;
            y = lens.y;
            z = lens.z;
            yaw = lens.yaw;
            pitch = lens.pitch;
            time = Playback.now().time();
        } else {
            // What the frame that was just drawn had in the middle.
            x = at(mc.player.prevX, mc.player.x, part);
            y = at(mc.player.prevY, mc.player.y, part) + mc.player.getEyeHeight();
            z = at(mc.player.prevZ, mc.player.z, part);
            yaw = mc.player.yaw;
            pitch = mc.player.pitch;
            time = System.nanoTime() / 1_000_000;
        }
        lines.append(String.format(Locale.ROOT, "%d,%.4f,%.4f,%.4f,%.3f,%.3f,%.4f,%.4f,%.4f,%d,%.3f%n", time, x, y, z, yaw, pitch,
                at(other.prevX, other.x, part), at(other.prevY, other.y, part), at(other.prevZ, other.z, part), other.damagedTimer, mc.player.attackAnimationProgress));
    }

    private static Entity named(Minecraft mc, String name) {
        for (Entity each : mc.world.getEntities()) if (each instanceof PlayerEntity && each != mc.player && each.getName().equals(name)) return each;
        return null;
    }

    private static double at(double from, double to, float part) {
        return from + (to - from) * part;
    }
}
