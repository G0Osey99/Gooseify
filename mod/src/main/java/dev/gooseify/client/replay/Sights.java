package dev.gooseify.client.replay;

import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where every other player was and looked, for looking through their eyes. The game begins a turn when the server says how
 * it ended, and is a tenth of a second late with it, or never gets there if they stop turning. This knows what comes
 * next, so a turn ends just when the server said it did.
 */
final class Sights {
    /** A server passes on where a player is and looks every 100 ms at most. A longer time without a word is one they stood still in. */
    private static final int STEP = 150;
    /** Two so close together were held up on the way. */
    private static final int TOGETHER = 40;
    /** A server cuts off what's less than a step of an angle, and of a place: on the whole, half a step is missing. */
    private static final float HALF_ANGLE = 180 / 256f;
    private static final double HALF_PLACE = 1 / 64.0;
    private static final int TICK = 50;
    /** In milliseconds: how far from a tick the server's may be before it's the next one's, and how much that changes in a tick. */
    private static final int SLACK = 8, GLIDE = 2;
    /** In blocks. Nobody walks that far in one step. */
    private static final double JUMP = 8;

    /** The place is NaN while they ride something. */
    record View(double x, double y, double z, float yaw, float pitch) {
    }

    /** What was said at one time: either where they are, or their yaw and pitch. */
    record Point(int time, double a, double b, double c, boolean jump) {
    }

    record Mark(int id, int x, int y, int z, int gone, List<Point> places, List<Point> looks) {
    }

    private static final class Player {
        int x, y, z;
        /** When they were taken away. */
        int gone = Integer.MAX_VALUE;
        final List<Point> places = new ArrayList<>(), looks = new ArrayList<>();

        /** Whether it was too far to walk, or from where nobody knows. */
        boolean moved(int time, boolean jump) {
            Point last = places.isEmpty() ? null : places.getLast();
            double a = x / 32.0 + HALF_PLACE, b = y / 32.0, c = z / 32.0 + HALF_PLACE;
            if (last == null || !(Math.abs(a - last.a) + Math.abs(b - last.b) + Math.abs(c - last.c) <= JUMP)) jump = true;
            add(places, new Point(time, a, b, c, jump));
            return jump;
        }

        /** On a horse or off it. A server says where the horse is, and nothing of who's on it. */
        void rides(int time) {
            add(places, new Point(time, Double.NaN, Double.NaN, Double.NaN, true));
        }

        void turned(int time, float yaw, float pitch, boolean jump) {
            // On past a full turn, so that the way from one to the next is the short one.
            double from = looks.isEmpty() ? yaw : looks.getLast().a;
            add(looks, new Point(time, from + MathHelper.wrapDegrees((float) (yaw - from)), pitch, 0, jump));
        }

        /** A server also says how far a head turned, by itself, and has that a tick later than the look. */
        void faced(int time, float yaw) {
            Point last = looks.getLast();
            if (time - last.time >= TOGETHER) turned(time, yaw, (float) last.b, false);
        }

        private static void add(List<Point> line, Point point) {
            Point last = line.isEmpty() ? null : line.getLast();
            if (last != null && point.time - last.time < TOGETHER) {
                if (last.jump) point = new Point(last.time, point.a, point.b, point.c, true);
                if (last.jump || !point.jump && line.size() > 1) line.removeLast();
            }
            line.add(point);
        }
    }

    private final Map<Integer, Player> players = new HashMap<>();
    /** When in a tick of 50 ms the server said something, as a hand on a clock that points to the middle of all those times. */
    private double beatX, beatY;
    private int heard;
    private double beat = TICK / 2.0;
    private boolean found;

    /** A record that's yet to be played. */
    void read(int type, int time, byte[] bytes, int from, int size) {
        if (type != 0x01 && type != 0x0C && type != 0x13 && type != 0x19 && type != 0x1B && (type < 0x15 || type > 0x18)) return;
        if (type >= 0x15 && type <= 0x19) beats(time);
        PacketByteBuf body = Packets.wrap(bytes, from, size);
        // Another server, which has its own numbers for everyone.
        if (type == 0x01) {
            for (Player player : players.values()) player.gone = Math.min(player.gone, time);
            return;
        }
        if (type == 0x13) {
            for (int left = body.readVarInt(); left > 0; left--) {
                Player player = players.get(body.readVarInt());
                if (player != null) player.gone = time;
            }
            return;
        }
        if (type == 0x1B) {
            Player rider = players.get(body.readInt());
            body.readInt();
            boolean leash = body.readUnsignedByte() == 1;
            if (rider != null && !leash) rider.rides(time);
            return;
        }
        int id = body.readVarInt();
        if (type == 0x0C) {
            body.readUuid();
            int x = body.readInt(), y = body.readInt(), z = body.readInt();
            float yaw = angle(body), pitch = angle(body);
            // Someone who died comes back under the same number. What they did before isn't played yet.
            Player player = players.computeIfAbsent(id, each -> new Player());
            player.gone = Integer.MAX_VALUE;
            player.x = x;
            player.y = y;
            player.z = z;
            player.moved(time, true);
            player.turned(time, yaw, pitch, true);
            return;
        }
        Player player = players.get(id);
        if (player == null) return;
        if (type == 0x19) {
            player.faced(time - TICK, angle(body));
            return;
        }
        if (type == 0x18) {
            player.x = body.readInt();
            player.y = body.readInt();
            player.z = body.readInt();
        } else if (type != 0x16) {
            player.x += body.readByte();
            player.y += body.readByte();
            player.z += body.readByte();
        }
        boolean jump = type != 0x16 && player.moved(time, false);
        if (type != 0x15) player.turned(time, angle(body), angle(body), jump);
    }

    private static float angle(PacketByteBuf body) {
        return body.readByte() * 360 / 256f + HALF_ANGLE;
    }

    /** Forgets what was over before this time. */
    void after(double time) {
        players.values().removeIf(player -> player.gone < time);
        for (Player player : players.values()) {
            // They're drawn up to a tick late.
            trim(player.places, time - 2 * TICK);
            trim(player.looks, time);
        }
    }

    private static void trim(List<Point> line, double time) {
        int gone = 0;
        while (gone + 2 < line.size() && line.get(gone + 2).time <= time) gone++;
        if (gone > 0) line.subList(0, gone).clear();
    }

    /** Whether the server said anything new of where they look, after one time and up to another. */
    boolean turned(int id, double after, double to) {
        Player player = players.get(id);
        if (player == null) return true;
        for (Point look : player.looks) if (look.time > after + beat && look.time <= to + beat) return true;
        return false;
    }

    /** Everything that moved in one of the server's ticks is said at once. */
    private void beats(int time) {
        if (time == heard) return;
        heard = time;
        double angle = Math.toRadians(time % TICK * 360.0 / TICK);
        beatX = beatX * 0.95 + Math.cos(angle);
        beatY = beatY * 0.95 + Math.sin(angle);
    }

    /** Once a tick: how long after it begins the server's own ticks come. */
    void tick(double before) {
        if (Math.hypot(beatX, beatY) < 1e-3) return;
        double is = Math.toDegrees(Math.atan2(beatY, beatX)) * TICK / 360 - before;
        // Whichever of the server's ticks is nearest to the one it was: a little before the replay's own is as good.
        double off = Math.IEEEremainder(is - beat, TICK);
        if (beat + off < -SLACK) off += TICK;
        if (beat + off > TICK + SLACK) off -= TICK;
        beat += found ? Math.clamp(off, -GLIDE, GLIDE) : off;
        found = true;
    }

    /** After a jump to another time. */
    void clear() {
        found = false;
        beat = TICK / 2.0;
    }

    /** In milliseconds, as {@link #tick} found it. */
    double beat() {
        return beat;
    }

    /**
     * What they had on their screen when the replay is at a time. Null for anyone who isn't a player, or isn't here yet.
     * What a server passes on in a tick is what they did in one of theirs. The look they did it with is said with it. But
     * where they are is said as of the end of that tick, and their game draws the way there only in the next.
     */
    View at(int id, double time) {
        Player player = players.get(id);
        if (player == null || player.places.getFirst().time > time + beat) return null;
        double[] place = at(player.places, Math.max(player.places.getFirst().time, time + beat - TICK)), look = at(player.looks, time + beat);
        return new View(place[0], place[1], place[2], (float) look[0], (float) Math.clamp(look[1], -90, 90));
    }

    private static double[] at(List<Point> line, double time) {
        int i = 0;
        while (i + 1 < line.size() && line.get(i + 1).time <= time) i++;
        Point from = line.get(i), to = i + 1 < line.size() ? line.get(i + 1) : from;
        double start = Math.max(from.time, to.time - STEP);
        if (to.jump || to == from || time <= start) return new double[]{from.a, from.b, from.c};
        Point before = i > 0 && !from.jump && start == from.time ? line.get(i - 1) : null, next = i + 2 < line.size() ? line.get(i + 2) : null;
        if (before != null && before.time >= from.time) before = null;
        if (next != null && (next.jump || next.time <= to.time || next.time - to.time > STEP)) next = null;
        double wide = to.time - start, part = (time - start) / wide;
        double earlier = before == null ? 0 : wide / Math.min(STEP, from.time - before.time), later = next == null ? 0 : wide / (next.time - to.time);
        return new double[]{curve(before == null ? 0 : (from.a - before.a) * earlier, from.a, to.a, next == null ? 0 : (next.a - to.a) * later, part),
                curve(before == null ? 0 : (from.b - before.b) * earlier, from.b, to.b, next == null ? 0 : (next.b - to.b) * later, part),
                curve(before == null ? 0 : (from.c - before.c) * earlier, from.c, to.c, next == null ? 0 : (next.c - to.c) * later, part)};
    }

    /** On from one to the other without a corner at either, by how fast it went before and goes afterwards. */
    private static double curve(double before, double from, double to, double after, double part) {
        double by = to - from, out = slope(before, by), in = slope(by, after), rest = 1 - part;
        return from + by * part * part * (3 - 2 * part) + part * rest * (out * rest - in * part);
    }

    private static double slope(double before, double after) {
        if (before * after <= 0) return 0;
        double least = Math.min(Math.abs(before), Math.abs(after)) * 3;
        return Math.clamp((before + after) / 2, -least, least);
    }

    List<Mark> mark() {
        List<Mark> marks = new ArrayList<>();
        players.forEach((id, player) -> marks.add(new Mark(id, player.x, player.y, player.z, player.gone, List.copyOf(player.places), List.copyOf(player.looks))));
        return marks;
    }

    void back(List<Mark> marks) {
        players.clear();
        for (Mark mark : marks) {
            Player player = new Player();
            player.x = mark.x;
            player.y = mark.y;
            player.z = mark.z;
            player.gone = mark.gone;
            player.places.addAll(mark.places);
            player.looks.addAll(mark.looks);
            players.put(mark.id, player);
        }
    }
}
