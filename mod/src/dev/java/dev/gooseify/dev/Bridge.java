package dev.gooseify.dev;

import dev.gooseify.client.replay.Playback;
import dev.gooseify.dev.mixin.MinecraftInvoker;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.options.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.HitResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Bridges backwards over nothing the way a player does, with a hand that's never quite still, and writes down where the
 * crosshair is in every frame and which blocks are there. A replay can write the same, so the two can be compared.
 */
final class Bridge {
    private static boolean on;
    private static int ticks;
    private static float yaw;
    private static StringBuilder lines;
    private static String name, whose;
    private static BlockPos from;
    private static int length;
    private static int dx, dz;
    private static final List<Integer> THERE = new ArrayList<>();

    private Bridge() {
    }

    /** bridging <yaw it looks at> or bridging off */
    static void start(Minecraft mc, String how) {
        on = !how.equals("off");
        if (on) yaw = Float.parseFloat(how);
        ticks = 0;
        for (KeyBinding key : new KeyBinding[]{mc.options.backKey, mc.options.sneakKey, mc.options.useKey}) KeyBinding.set(key.getKeyCode(), false);
    }

    static void tick(Minecraft mc) {
        if (!on || mc.player == null || mc.screen != null) return;
        mc.focused = true;
        ticks++;
        // Soon enough to stop: the key only counts from the next tick on.
        double back = Math.toRadians(yaw), ahead = 0.25;
        BlockPos under = new BlockPos(mc.player.x + Math.sin(back) * ahead, mc.player.y - 0.5, mc.player.z - Math.cos(back) * ahead);
        boolean edge = mc.world.getBlockState(under).getBlock().getMaterial() == Material.AIR;
        KeyBinding.set(mc.options.backKey.getKeyCode(), true);
        KeyBinding.set(mc.options.sneakKey.getKeyCode(), edge || ticks < 10);
        HitResult at = mc.crosshairTarget;
        // Only on the side of the last block, where the bridge goes on.
        if (at != null && at.type == HitResult.Type.BLOCK && at.face.getAxis() != Direction.Axis.Y && at.getPos().getY() == MathHelper.floor(mc.player.y - 0.5)
                && at.face == Direction.byRotation(yaw).getOpposite()) KeyBinding.click(mc.options.useKey.getKeyCode());
    }

    static void frame(Minecraft mc) {
        // First, since what turns it here is only seen in the next frame.
        if (lines != null) write(mc);
        if (on && mc.player != null && mc.screen == null) {
            double t = System.nanoTime() / 1e9;
            // Slow swings and a quick tremble, as a hand on a mouse has.
            float to = yaw + (float) (7 * Math.sin(t * 2.3) + 2.5 * Math.sin(t * 9.1)), down = 81 + (float) (1.3 * Math.sin(t * 3.7) + 0.5 * Math.sin(t * 13));
            mc.player.lastYaw += to - mc.player.yaw;
            mc.player.lastPitch += down - mc.player.pitch;
            mc.player.yaw = to;
            mc.player.pitch = down;
        }
    }

    /** crosshair <file> <whose> <x> <y> <z of the first block> <dx> <dz> <how many>, then crosshair end */
    static void watch(String[] a) {
        if (a[1].equals("end")) {
            try {
                Files.writeString(Path.of(System.getProperty("gooseify.shots")).resolve(name + ".csv"), lines);
            } catch (IOException e) {
                Harness.say("CHECK FAILED: " + e);
            }
            lines = null;
            return;
        }
        name = a[1];
        whose = a[2];
        from = new BlockPos(Integer.parseInt(a[3]), Integer.parseInt(a[4]), Integer.parseInt(a[5]));
        dx = Integer.parseInt(a[6]);
        dz = Integer.parseInt(a[7]);
        length = Integer.parseInt(a[8]);
        THERE.clear();
        lines = new StringBuilder("time,x,y,z,yaw,pitch,part,new\n");
    }

    private static void write(Minecraft mc) {
        if (mc.world == null || mc.player == null) return;
        float part = ((MinecraftInvoker) mc).dev$timer().partialTick;
        double time, x, y, z;
        float across, down;
        if (Playback.on()) {
            var lens = Playback.now().lens;
            LivingEntity seen = lens.watched();
            if (seen == null || !seen.getName().equals(whose)) return;
            time = Playback.now().time();
            x = lens.x;
            y = lens.y;
            z = lens.z;
            across = lens.yaw;
            down = lens.pitch;
        } else {
            Entity me = mc.player;
            time = System.nanoTime() / 1e6;
            x = me.prevX + (me.x - me.prevX) * part;
            y = me.prevY + (me.y - me.prevY) * part + me.getEyeHeight();
            z = me.prevZ + (me.z - me.prevZ) * part;
            across = me.yaw;
            down = me.pitch;
        }
        StringBuilder made = new StringBuilder();
        for (int i = 0; i < length; i++) {
            if (THERE.contains(i) || mc.world.getBlockState(from.add(dx * i, 0, dz * i)).getBlock().getMaterial() == Material.AIR) continue;
            THERE.add(i);
            made.append(made.isEmpty() ? "" : " ").append(i);
        }
        lines.append(String.format(Locale.ROOT, "%.3f,%.4f,%.4f,%.4f,%.3f,%.3f,%.3f,%s%n", time, x, y, z, across, down, part, made));
    }
}
