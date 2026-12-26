package dev.gooseify.client.replay;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.state.BlockState;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Where another player must have aimed. A server only passes on a look once it has turned by 5.6 degrees, so it's never
 * known better than that. But whoever places a block has their crosshair on the side they put it against, whoever mines
 * one has it on that, and whoever hits someone has it on them. So the view is turned the little that's missing in time
 * for each of those, and stays there until the server says more.
 */
final class Aims {
    /** Ticks it has to turn. What they hit is drawn at least that late. */
    private static final int AHEAD = 3;
    /** In degrees. More than that is missing only if it was someone else's doing. */
    private static final double MOST = 12;
    /** In milliseconds from a swing to the block it placed. A server says so a tick later. */
    private static final int SWING = 120;
    /** The same to a hit, either way. In a fight nearly everybody swings all the time, and only this tells whose it was. */
    private static final int TOGETHER = 15;
    /** From the eyes, in blocks: how far a player reaches a block, and another player who has moved on since. */
    private static final double REACH = 5.5, ARM = 4.5;
    /** From the edge of it to where the crosshair goes at least, in blocks. */
    private static final double INSIDE = 0.15;
    /** In degrees: how closely it's looked for, and in how many directions. */
    private static final double FINE = 0.2;
    private static final int AROUND = 48;

    private enum Kind {
        SWUNG, HURT, BLOCK, MINED
    }

    /** How many ticks later than in the recording one player is thought to have seen someone. */
    interface Late {
        double of(PlayerEntity who, Entity seen);
    }

    /** What the server said someone did, or what became of a block. What is a state or how far it's mined. */
    record Act(int time, Kind kind, int who, BlockPos pos, int what) {
    }

    /** From one corner to the other. A side of a block is as thin as nothing. */
    record Target(double x1, double y1, double z1, double x2, double y2, double z2) {
        static Target side(BlockPos of, Direction side) {
            double x = of.getX(), y = of.getY(), z = of.getZ(), in = INSIDE;
            return switch (side) {
                case DOWN -> new Target(x + in, y, z + in, x + 1 - in, y, z + 1 - in);
                case UP -> new Target(x + in, y + 1, z + in, x + 1 - in, y + 1, z + 1 - in);
                case NORTH -> new Target(x + in, y + in, z, x + 1 - in, y + 1 - in, z);
                case SOUTH -> new Target(x + in, y + in, z + 1, x + 1 - in, y + 1 - in, z + 1);
                case WEST -> new Target(x, y + in, z + in, x, y + 1 - in, z + 1 - in);
                case EAST -> new Target(x + 1, y + in, z + in, x + 1, y + 1 - in, z + 1 - in);
            };
        }

        /** All of a block that fills this much. Many are thinner than what's left out at the edges. */
        static Target whole(double x1, double y1, double z1, double x2, double y2, double z2) {
            double x = inside(x1, x2), y = inside(y1, y2), z = inside(z1, z2);
            return new Target(x1 + x, y1 + y, z1 + z, x2 - x, y2 - y, z2 - z);
        }

        private static double inside(double from, double to) {
            return Math.clamp((to - from) / 3, 0, INSIDE);
        }

        double away(Vec3d eye) {
            double dx = Math.clamp(eye.x, x1, x2) - eye.x, dy = Math.clamp(eye.y, y1, y2) - eye.y, dz = Math.clamp(eye.z, z1, z2) - eye.z;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        /** Whether someone looking that way has it in the middle of their screen. */
        boolean isHit(Vec3d eye, double yaw, double pitch) {
            double turn = Math.toRadians(yaw), tip = Math.toRadians(pitch);
            double[] from = {eye.x, eye.y, eye.z}, way = {-Math.sin(turn) * Math.cos(tip), -Math.sin(tip), Math.cos(turn) * Math.cos(tip)}, low = {x1, y1, z1}, high = {x2, y2, z2};
            double near = 0, far = Double.MAX_VALUE;
            for (int i = 0; i < 3; i++) {
                if (Math.abs(way[i]) < 1e-9) {
                    if (from[i] < low[i] || from[i] > high[i]) return false;
                    continue;
                }
                double a = (low[i] - from[i]) / way[i], b = (high[i] - from[i]) / way[i];
                near = Math.max(near, Math.min(a, b));
                far = Math.min(far, Math.max(a, b));
            }
            return near <= far + 1e-9;
        }

        /**
         * The turn from yaw and pitch that has it in the middle, as near as can be to the turn they're in already. Null if
         * that's too far to be true.
         */
        double[] turn(Vec3d eye, double yaw, double pitch, double[] now) {
            if (isHit(eye, yaw + now[0], pitch + now[1])) return now;
            // Further and further out, all around.
            for (double by = FINE; by <= 2 * MOST; by += FINE) {
                for (int i = 0; i < AROUND; i++) {
                    double way = 2 * Math.PI * i / AROUND, right = now[0] + by * Math.cos(way), down = now[1] + by * Math.sin(way);
                    if (Math.hypot(right, down) <= MOST && Math.abs(pitch + down) <= 90 && isHit(eye, yaw + right, pitch + down)) return new double[]{right, down};
                }
            }
            return null;
        }
    }

    /** In the order they came. */
    private final List<Act> acts = new ArrayList<>();
    private int watched;
    /** How far the view is turned from what the server said, in degrees: when this tick begins and when it ends. */
    private double[] now = {0, 0}, next = now;
    /** When what turned it was. */
    private double turned;

    /** A record that's yet to be played. */
    void read(int type, int time, byte[] bytes, int from, int size) {
        if (type != 0x0B && type != 0x1A && type != 0x22 && type != 0x23 && type != 0x25) return;
        PacketByteBuf body = Packets.wrap(bytes, from, size);
        switch (type) {
            case 0x0B -> {
                int who = body.readVarInt();
                if (body.readUnsignedByte() == 0) acts.add(new Act(time, Kind.SWUNG, who, null, 0));
            }
            // Hurt, or killed.
            case 0x1A -> {
                int who = body.readInt(), what = body.readByte();
                if (what == 2 || what == 3) acts.add(new Act(time, Kind.HURT, who, null, 0));
            }
            case 0x23 -> acts.add(new Act(time, Kind.BLOCK, 0, body.readBlockPos(), body.readVarInt()));
            case 0x22 -> {
                int x = body.readInt() << 4, z = body.readInt() << 4, count = body.readVarInt();
                // More at once is an explosion or a game that builds something.
                for (int i = 0; i < Math.min(count, 8); i++) {
                    int at = body.readShort();
                    acts.add(new Act(time, Kind.BLOCK, 0, new BlockPos(x + (at >> 12 & 15), at & 255, z + (at >> 8 & 15)), body.readVarInt()));
                }
            }
            case 0x25 -> acts.add(new Act(time, Kind.MINED, body.readVarInt(), body.readBlockPos(), body.readByte()));
        }
    }

    /** Forgets what's too long before this time. */
    void after(double time) {
        acts.removeIf(act -> act.time < time - 2 * SWING);
    }

    List<Act> mark() {
        return List.copyOf(acts);
    }

    void back(List<Act> mark) {
        acts.clear();
        acts.addAll(mark);
    }

    /** After a jump to another time, or to someone else. */
    void clear() {
        now = next = new double[]{0, 0};
        turned = Double.NEGATIVE_INFINITY;
    }

    /**
     * Once a tick. What came by a time was played with it, and is seen when their view is a tick before it: that's when the
     * tick begins to be drawn.
     */
    void tick(ClientWorld world, LivingEntity who, Sights sights, Trails trails, double time) {
        if (who.getNetworkId() != watched) clear();
        watched = who.getNetworkId();
        now = next;
        for (Act act : acts) {
            int ahead = (int) Math.ceil((act.time - time) / Playback.TICK);
            if (ahead < 1) continue;
            if (ahead > AHEAD) break;
            double then = time + (ahead - 1) * Playback.TICK;
            Sights.View view = sights.at(watched, then);
            if (view == null || Double.isNaN(view.x())) continue;
            Vec3d eye = new Vec3d(view.x(), view.y() + who.getEyeHeight(), view.z());
            double[] turn = turn(targets(world, who, act, eye, trails, ahead), eye, view);
            if (turn == null) continue;
            next = new double[]{now[0] + (turn[0] - now[0]) / ahead, now[1] + (turn[1] - now[1]) / ahead};
            turned = then;
            return;
        }
        // Nothing to go by but the server's word, once there's a new one.
        if (sights.turned(watched, turned + Playback.TICK / 2.0, time)) next = Math.hypot(now[0], now[1]) < 0.05 ? new double[]{0, 0} : new double[]{now[0] / 2, now[1] / 2};
    }

    /** Every hit since the last tick, by whoever it was, says when they saw whom they hit. */
    void hits(ClientWorld world, Sights sights, Trails trails, Pings pings, double before, double until, Late late) {
        for (Act act : acts) {
            if (act.kind != Kind.HURT || act.time <= before || act.time > until) continue;
            Entity hurt = world.getEntity(act.who);
            if (hurt == null) continue;
            for (Act swing : acts) {
                if (swing.kind != Kind.SWUNG || swing.who == act.who || Math.abs(swing.time - act.time) > TOGETHER) continue;
                if (!(world.getEntity(swing.who) instanceof PlayerEntity player)) continue;
                Sights.View view = sights.at(swing.who, before);
                if (view == null || Double.isNaN(view.x()) || Math.hypot(hurt.x - view.x(), hurt.z - view.z()) > 2 * ARM) continue;
                double thought = late.of(player, hurt);
                pings.hit(player.getUuid(), more -> {
                    double[] at = trails.ago(hurt, (float) (thought + more / Playback.TICK));
                    return at == null ? Double.NaN : Math.IEEEremainder(Math.toDegrees(Math.atan2(view.x() - at[3], at[5] - view.z())) - view.yaw(), 360);
                });
            }
        }
    }

    private double[] turn(List<Target> targets, Vec3d eye, Sights.View view) {
        double[] best = null;
        for (Target target : targets) {
            double[] turn = target.turn(eye, view.yaw(), view.pitch(), now);
            if (turn != null && (best == null || by(turn) < by(best))) best = turn;
        }
        return best;
    }

    private double by(double[] turn) {
        return Math.hypot(turn[0] - now[0], turn[1] - now[1]);
    }

    /** What they had their crosshair on for this, any one of them. None if it wasn't them. */
    private List<Target> targets(ClientWorld world, LivingEntity who, Act act, Vec3d eye, Trails trails, int ahead) {
        List<Target> found = new ArrayList<>();
        switch (act.kind) {
            case MINED -> {
                if (act.who == watched && act.what >= 0 && act.what < 10) found.add(whole(world, act.pos));
            }
            case HURT -> {
                Entity hurt = act.who == watched ? null : world.getEntity(act.who);
                if (hurt != null && swung(act.time - TOGETHER, act.time + TOGETHER)) found.add(trails.seen(hurt, ahead));
            }
            case BLOCK -> {
                Block block = block(act.what), was = world.getBlockState(act.pos).getBlock();
                if (block.getMaterial().isReplaceable()) {
                    if (mines(act)) found.add(whole(world, act.pos));
                } else if (was.getMaterial().isReplaceable() && swung(act.time - SWING, act.time + TOGETHER) && holds(who, block)) {
                    for (Direction to : Direction.values()) {
                        BlockPos against = act.pos.offset(to);
                        if (isThere(world, against, act) && faces(eye, act.pos, to)) found.add(Target.side(against, to.getOpposite()));
                    }
                }
            }
            default -> {
            }
        }
        double reach = act.kind == Kind.HURT ? ARM : REACH;
        found.removeIf(target -> target == null || target.away(eye) > reach);
        return found;
    }

    /** As a server writes it. Air if there's no such block. */
    private static Block block(int state) {
        BlockState known = Block.STATE_REGISTRY.get(state);
        return known == null ? Blocks.AIR : known.getBlock();
    }

    private static Target whole(ClientWorld world, BlockPos pos) {
        Block block = world.getBlockState(pos).getBlock();
        block.updateShape(world, pos);
        double x = pos.getX(), y = pos.getY(), z = pos.getZ();
        return Target.whole(x + block.getMinX(), y + block.getMinY(), z + block.getMinZ(), x + block.getMaxX(), y + block.getMaxY(), z + block.getMaxZ());
    }

    /** Whether they moved their arm between these times. */
    private boolean swung(int from, int to) {
        for (Act act : acts) if (act.kind == Kind.SWUNG && act.who == watched && act.time >= from && act.time <= to) return true;
        return false;
    }

    /** Whether they're the one who was mining the block that's gone. */
    private boolean mines(Act gone) {
        for (Act act : acts) if (act.kind == Kind.MINED && act.who == watched && act.pos.equals(gone.pos) && act.time <= gone.time) return true;
        return false;
    }

    /** The last of them leaves their hand just before it's said to be in the world. */
    private static boolean holds(LivingEntity who, Block block) {
        ItemStack item = who.getEquipment(0);
        return item == null || item.getItem() instanceof BlockItem held && held.getBlock() == block;
    }

    /** A block that's there by then: perhaps they place it just before. */
    private boolean isThere(ClientWorld world, BlockPos pos, Act then) {
        if (!world.getBlockState(pos).getBlock().getMaterial().isReplaceable()) return true;
        for (Act act : acts) {
            if (act == then) return false;
            if (act.kind == Kind.BLOCK && act.pos.equals(pos) && !block(act.what).getMaterial().isReplaceable()) return true;
        }
        return false;
    }

    /** Whether that side of the empty place is on the far side of it, seen from the eyes. */
    private static boolean faces(Vec3d eye, BlockPos empty, Direction side) {
        return switch (side) {
            case DOWN -> eye.y > empty.getY();
            case UP -> eye.y < empty.getY() + 1;
            case NORTH -> eye.z > empty.getZ();
            case SOUTH -> eye.z < empty.getZ() + 1;
            case WEST -> eye.x > empty.getX();
            case EAST -> eye.x < empty.getX() + 1;
        };
    }

    /** What the server said of them, this far from a tick to the next, turned to where they must have looked. */
    Sights.View correct(Sights.View said, float partial) {
        double right = now[0] + (next[0] - now[0]) * partial, down = now[1] + (next[1] - now[1]) * partial;
        return new Sights.View(said.x(), said.y(), said.z(), said.yaw() + (float) right, (float) Math.clamp(said.pitch() + down, -90, 90));
    }

    boolean isFor(int id) {
        return id == watched;
    }
}
