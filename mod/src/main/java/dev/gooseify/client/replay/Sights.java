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
            double a = x / 32.0, b = y / 32.0, c = z / 32.0;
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

    /** A record that's yet to be played. How far a head turned is left out: a server has that a tick later than the look. */
    void read(int type, int time, byte[] bytes, int from, int size) {
        if (type != 0x01 && type != 0x0C && type != 0x13 && type != 0x1B && (type < 0x15 || type > 0x18)) return;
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
        return body.readByte() * 360 / 256f;
    }

    /** Forgets what was over before this time. */
    void after(double time) {
        players.values().removeIf(player -> player.gone < time);
        for (Player player : players.values()) {
            trim(player.places, time);
            trim(player.looks, time);
        }
    }

    private static void trim(List<Point> line, double time) {
        int gone = 0;
        while (gone + 2 < line.size() && line.get(gone + 2).time <= time) gone++;
        if (gone > 0) line.subList(0, gone).clear();
    }

    /** Null for anyone who isn't a player, or isn't here yet. */
    View at(int id, double time) {
        Player player = players.get(id);
        if (player == null || player.places.getFirst().time > time) return null;
        double[] place = at(player.places, time), look = at(player.looks, time);
        return new View(place[0], place[1], place[2], (float) look[0], (float) look[1]);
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
