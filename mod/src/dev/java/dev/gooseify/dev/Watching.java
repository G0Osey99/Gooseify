package dev.gooseify.dev;

import dev.gooseify.client.replay.CameraPath;
import dev.gooseify.client.replay.Filming;
import dev.gooseify.client.replay.Lens;
import dev.gooseify.client.replay.Playback;
import dev.gooseify.dev.mixin.ScreenInvoker;
import net.minecraft.block.Block;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.scoreboard.ScoreboardScore;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** What a script does with a replay that's being watched. */
final class Watching {
    private Watching() {
    }

    static void run(String[] a) {
        Playback replay = Playback.now();
        if (replay == null) {
            Harness.say("CHECK FAILED: no replay is on");
            return;
        }
        Lens lens = replay.lens;
        switch (a[1]) {
            case "to" -> {
                long from = System.nanoTime();
                int was = replay.time();
                replay.to(Integer.parseInt(a[2]));
                Harness.say(String.format("REPLAY from %d to %d in %.1f ms", was, replay.time(), (System.nanoTime() - from) / 1e6));
            }
            case "speed" -> replay.speed = Double.parseDouble(a[2]);
            case "play" -> replay.playing = true;
            case "pause" -> replay.playing = false;
            case "eyes", "around" -> {
                for (Entity entity : Minecraft.getInstance().world.getEntities()) {
                    if (entity instanceof LivingEntity && entity != Minecraft.getInstance().player && entity.getName().equals(a[2])) lens.watch(entity, a[1].equals("eyes") ? Lens.Mode.EYES : Lens.Mode.AROUND);
                }
            }
            // free <x> <y> <z> <yaw> <pitch>
            case "free" -> {
                lens.free();
                lens.x = Double.parseDouble(a[2]);
                lens.y = Double.parseDouble(a[3]);
                lens.z = Double.parseDouble(a[4]);
                lens.yaw = Float.parseFloat(a[5]);
                lens.pitch = Float.parseFloat(a[6]);
            }
            // is <mode>: fails if it's seen in another way
            case "is" -> {
                if (lens.mode != Lens.Mode.valueOf(a[2])) Harness.say("CHECK FAILED: the camera is " + lens.mode + ", not " + a[2]);
            }
            // clear: fails if the camera is inside a block, or so near one that it's cut open
            case "clear" -> {
                double d = 0.1;
                Box near = new Box(lens.x - d, lens.y - d, lens.z - d, lens.x + d, lens.y + d, lens.z + d);
                if (!Minecraft.getInstance().world.getBlockCollisions(near).isEmpty()) Harness.say(String.format("CHECK FAILED: the camera is in a block at %.2f %.2f %.2f", lens.x, lens.y, lens.z));
            }
            // turn <right> <down>: as the mouse does, in its own steps
            case "turn" -> {
                Harness.turnX = Integer.parseInt(a[2]);
                Harness.turnY = -Integer.parseInt(a[3]);
            }
            // click <0 or 1>: a mouse button on whatever is in the middle
            case "click" -> ((ScreenInvoker) Minecraft.getInstance().screen).dev$mouseClicked(0, 0, Integer.parseInt(a[2]));
            case "path" -> lens.mode = Lens.Mode.PATH;
            case "point" -> CameraPath.put(replay.replay.info().path, lens.point(replay.time()));
            case "fov" -> lens.wide = Float.parseFloat(a[2]);
            case "gui" -> replay.gui = a[2].equals("on");
            case "chat" -> replay.chat = a[2].equals("on");
            case "names" -> replay.names = a[2].equals("on");
            // film <from> <to> <speed> <WIDE | TALL>
            case "film" -> {
                try {
                    long from = System.nanoTime();
                    Filming.start(new Filming.Plan(Integer.parseInt(a[2]), Integer.parseInt(a[3]), Double.parseDouble(a[4]), Filming.Shape.valueOf(a[5])),
                            (filming, clip) -> Harness.say(String.format(clip == null && !filming.wasCancelled() ? "CHECK FAILED: no clip%s after %d frames and %.1f s" : "FILM %s: %d frames in %.1f s",
                                    clip == null ? "" : clip.getFileName(), filming.taken(), (System.nanoTime() - from) / 1e9)));
                } catch (IOException e) {
                    Harness.say("CHECK FAILED: " + e);
                }
            }
            // block <x> <y> <z> <id>: fails if it's something else
            case "block" -> {
                var state = Minecraft.getInstance().world.getBlockState(new BlockPos(Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4])));
                String is = Block.REGISTRY.getKey(state.getBlock()).getPath();
                if (!is.equals(a[5])) Harness.say("CHECK FAILED: at " + replay.time() + " that block is " + is + ", not " + a[5]);
            }
            // sign <x> <y> <z> <its first line>
            case "sign" -> {
                var sign = Minecraft.getInstance().world.getBlockEntity(new BlockPos(Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4])));
                String is = sign instanceof SignBlockEntity written && written.lines[0] != null ? written.lines[0].getString() : String.valueOf(sign);
                if (!is.equals(a[5])) Harness.say("CHECK FAILED: at " + replay.time() + " that sign says " + is + ", not " + a[5]);
            }
            // at: when it is, where the camera is, and how many of each thing there are
            case "at" -> {
                Map<String, Integer> kinds = new TreeMap<>();
                for (Entity entity : Minecraft.getInstance().world.getEntities()) kinds.merge(entity.getName(), 1, Integer::sum);
                Harness.say(String.format("REPLAY at %d of %d%s, %s at %.2f %.2f %.2f looking %.1f %.1f, %.0f wide, with %s", replay.time(), replay.length, replay.playing ? "" : " paused", lens.mode, lens.x, lens.y, lens.z, lens.yaw, lens.pitch, lens.fov, kinds));
                List<String> scores = new ArrayList<>();
                for (ScoreboardScore score : Minecraft.getInstance().world.getScoreboard().getScores()) scores.add(score.getObjective().getName() + " " + score.getOwner() + " " + score.get());
                Harness.say("REPLAY scores " + scores);
            }
            default -> throw new IllegalArgumentException(String.join(" ", a));
        }
    }
}
