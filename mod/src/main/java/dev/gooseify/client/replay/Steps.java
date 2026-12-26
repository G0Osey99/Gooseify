package dev.gooseify.client.replay;

import io.netty.buffer.Unpooled;
import net.minecraft.util.math.MathHelper;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** What the player who recorded did, tick by tick, and where they'll be looking next. It reads a little ahead of the rest. */
final class Steps {
    /** With what their own game did in that tick, and what their screen showed on the way to it, or null. */
    private record Move(int time, byte[] body, List<Own> own, Glance glance) {
    }

    /** One thing their own game did, as a packet under its number. */
    record Own(int time, int type, byte[] body) {
    }

    record Step(int tick, int time, double shift, byte[] body, List<Own> own, Glance glance) {
    }

    /** Frames are how the mouse got there, or null if nobody wrote that down. */
    record Look(int tick, float yaw, float pitch, float[] frames) {
    }

    /** Everything about where it is, to come back to. */
    record Mark(Track.Spot spot, int read, boolean ended, Pace.State pace, double shift, List<Own> own, Glance glance, List<Move> moves, List<Step> steps, List<Look> looks, List<Sights.Mark> others, List<Told.Sound> told, List<Aims.Act> aims) {
    }

    final Sights others = new Sights();
    final Told told = new Told();
    final Aims aims = new Aims();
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
    /** Read, but whose move is still to come. */
    private List<Own> own = new ArrayList<>();
    private Glance glance;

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
            try {
                read(track.type(), track.bytes(), track.from(), track.size());
            } catch (RuntimeException e) {
                // A record that makes no sense. Whoever plays it says so.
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
            steps.add(new Step(at, move.time, pace.shift(), move.body, move.own, move.glance));
            float[] look = Self.look(move.body), frames = move.glance == null || move.glance.frames().length == 0 ? null : move.glance.frames();
            if (look != null) looks.add(new Look(at, look[0], look[1], frames));
            // It turned and came back.
            else if (frames != null && !looks.isEmpty()) looks.add(new Look(at, looks.getLast().yaw, looks.getLast().pitch, frames));
        }
        while (looks.size() > 1 && second().tick < tick) looks.poll();
    }

    private void read(int type, byte[] bytes, int from, int size) {
        switch (type) {
            case Packets.SELF -> {
                moves.add(new Move(read, Arrays.copyOfRange(bytes, from, from + size), own, glance));
                own = new ArrayList<>();
                glance = null;
            }
            case Packets.OWN -> {
                if (size == 0 || !Packets.isOwn(bytes[from])) return;
                own.add(new Own(read, bytes[from], Arrays.copyOfRange(bytes, from + 1, from + size)));
                told.read(bytes[from], read, bytes, from + 1, size - 1);
            }
            case Packets.APP -> {
            }
            case Packets.GLANCE -> glance = Glance.read(Unpooled.wrappedBuffer(bytes, from, size));
            default -> {
                others.read(type, read, bytes, from, size);
                aims.read(type, read, bytes, from, size);
                told.read(type, read, bytes, from, size);
            }
        }
    }

    private Look second() {
        var each = looks.iterator();
        each.next();
        return each.next();
    }

    /** What they did in this tick, one thing after another. */
    List<Step> take(int tick) {
        List<Step> taken = new ArrayList<>(1);
        while (!steps.isEmpty() && steps.getFirst().tick <= tick) {
            taken.add(steps.poll());
            shift = taken.getLast().shift;
        }
        return taken;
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
        if (c.tick == tick + 1 && c.frames != null) return Glance.between(b, c, partial);
        float yaw = curve(near(a.yaw - b.yaw), 0, near(c.yaw - b.yaw), near(c.yaw - b.yaw) + near(d.yaw - c.yaw), partial);
        return new Look(tick, b.yaw + yaw, curve(a.pitch, b.pitch, c.pitch, d.pitch, partial), null);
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

    static float near(float degrees) {
        return MathHelper.wrapDegrees(degrees);
    }

    Mark mark() {
        return new Mark(track.spot(), read, ended, pace.state(), shift, List.copyOf(own), glance, List.copyOf(moves), List.copyOf(steps), List.copyOf(looks), others.mark(), told.mark(), aims.mark());
    }

    void back(Mark mark) throws IOException {
        track.to(mark.spot);
        read = mark.read;
        ended = mark.ended;
        pace.to(mark.pace);
        shift = mark.shift;
        own = new ArrayList<>(mark.own);
        glance = mark.glance;
        moves.clear();
        moves.addAll(mark.moves);
        steps.clear();
        steps.addAll(mark.steps);
        looks.clear();
        looks.addAll(mark.looks);
        others.back(mark.others);
        told.back(mark.told);
        aims.back(mark.aims);
    }
}
