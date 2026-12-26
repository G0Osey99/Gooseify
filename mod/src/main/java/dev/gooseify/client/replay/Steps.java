package dev.gooseify.client.replay;

import net.minecraft.util.math.MathHelper;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;

/** What the player who recorded did, tick by tick, and where they'll be looking next. It reads a little ahead of the rest. */
final class Steps {
    private record Move(int time, byte[] body) {
    }

    private record Step(int tick, double shift, byte[] body) {
    }

    record Look(int tick, float yaw, float pitch) {
    }

    /** Everything about where it is, to come back to. */
    record Mark(Track.Spot spot, int read, boolean ended, Pace.State pace, double shift, List<Move> moves, List<Step> steps, List<Look> looks, List<Sights.Mark> others, List<Told.Sound> told) {
    }

    final Sights others = new Sights();
    final Told told = new Told();
    private final Track track;
    private final Pace pace = new Pace();
    /** Read, but still without a tick. */
    private final ArrayDeque<Move> moves = new ArrayDeque<>();
    /** Still to be played. */
    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    /** From the last tick on. */
    private final ArrayDeque<Look> looks = new ArrayDeque<>();
    private final int[] times = new int[Pace.MOST];
    private int read = -1;
    private boolean ended;
    private double shift;

    Steps(ReplayFile file) {
        track = new Track(file);
    }

    /** Before the moves of a tick are taken. */
    void to(int tick) {
        // The view needs two ticks more than the player, and a move can be played as much as ten before its time.
        int needed = (tick + 3 + Pace.MOST) * Pace.TICK;
        while (!ended && read <= needed + Pace.AHEAD) {
            try {
                ended = !track.next();
            } catch (IOException e) {
                // Whoever plays the rest of it gets here in a moment, and says so.
                ended = true;
            }
            if (ended) break;
            read = track.time();
            if (track.type() == Packets.SELF) moves.add(new Move(read, Arrays.copyOfRange(track.bytes(), track.from(), track.from() + track.size())));
            else {
                try {
                    others.read(track.type(), read, track.bytes(), track.from(), track.size());
                    told.read(track.type(), read, track.bytes(), track.from(), track.size());
                } catch (RuntimeException e) {
                    // A record that makes no sense. Whoever plays it says so.
                }
            }
        }
        while (!moves.isEmpty() && moves.getFirst().time <= needed) {
            int count = 0;
            for (Move move : moves) {
                if (count == times.length || move.time > moves.getFirst().time + Pace.AHEAD) break;
                times[count++] = move.time;
            }
            Move move = moves.poll();
            // The first is how it all began, before any tick.
            int at = move.time == 0 ? 0 : pace.next(times, count);
            steps.add(new Step(at, pace.shift(), move.body));
            float[] look = Self.look(move.body);
            if (look != null) looks.add(new Look(at, look[0], look[1]));
        }
        while (looks.size() > 1 && second().tick < tick) looks.poll();
    }

    private Look second() {
        var each = looks.iterator();
        each.next();
        return each.next();
    }

    /** What they did in this tick, one thing after another. Null when that's all. */
    byte[] take(int tick) {
        if (steps.isEmpty() || steps.getFirst().tick > tick) return null;
        Step step = steps.poll();
        shift = step.shift;
        return step.body;
    }

    /** How long after it happened something is seen, in milliseconds. */
    double shift() {
        return shift;
    }

    /**
     * Where they look, this far from a tick to the next. The game turns the view with the mouse in every frame, and never
     * waits for a tick with it as it does with everything that moves. Null if it was never written down.
     */
    Look look(int tick, float partial) {
        Look a = null, b = null, c = null, d = null;
        for (Look look : looks) {
            if (a == null || look.tick < tick) a = look;
            if (b == null || look.tick <= tick) b = look;
            if (c == null || look.tick <= tick + 1) c = look;
            if (d == null || look.tick <= tick + 2) d = look;
        }
        if (a == null) return null;
        float yaw = curve(near(a.yaw - b.yaw), 0, near(c.yaw - b.yaw), near(c.yaw - b.yaw) + near(d.yaw - c.yaw), partial);
        return new Look(tick, b.yaw + yaw, curve(a.pitch, b.pitch, c.pitch, d.pitch, partial));
    }

    /** A smooth line through four points, from the second to the third. It never goes past either. */
    static float curve(float a, float b, float c, float d, float at) {
        float from = slope(b - a, c - b), to = slope(c - b, d - c), rest = 1 - at;
        return b + (c - b) * at * at * (3 - 2 * at) + at * rest * (from * rest - to * at);
    }

    private static float slope(float before, float after) {
        if (before * after <= 0) return 0;
        float least = Math.min(Math.abs(before), Math.abs(after)) * 3;
        return Math.clamp((before + after) / 2, -least, least);
    }

    private static float near(float degrees) {
        return MathHelper.wrapDegrees(degrees);
    }

    Mark mark() {
        return new Mark(track.spot(), read, ended, pace.state(), shift, List.copyOf(moves), List.copyOf(steps), List.copyOf(looks), others.mark(), told.mark());
    }

    void back(Mark mark) throws IOException {
        track.to(mark.spot);
        read = mark.read;
        ended = mark.ended;
        pace.to(mark.pace);
        shift = mark.shift;
        moves.clear();
        moves.addAll(mark.moves);
        steps.clear();
        steps.addAll(mark.steps);
        looks.clear();
        looks.addAll(mark.looks);
        others.back(mark.others);
        told.back(mark.told);
    }
}
