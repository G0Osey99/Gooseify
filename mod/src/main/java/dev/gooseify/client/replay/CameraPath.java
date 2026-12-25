package dev.gooseify.client.replay;

import com.google.gson.JsonObject;

import java.util.Comparator;
import java.util.List;

/** A smooth flight through points the player set, each at its own time in the replay. */
public final class CameraPath {
    /** Where the camera's eye is, where it looks and how wide it sees. */
    public record Point(int at, double x, double y, double z, float yaw, float pitch, float fov) {
        JsonObject save() {
            JsonObject json = new JsonObject();
            json.addProperty("at", at);
            json.addProperty("x", round(x));
            json.addProperty("y", round(y));
            json.addProperty("z", round(z));
            json.addProperty("yaw", round(yaw));
            json.addProperty("pitch", round(pitch));
            json.addProperty("fov", round(fov));
            return json;
        }

        static Point load(JsonObject json) {
            return new Point(json.get("at").getAsInt(), json.get("x").getAsDouble(), json.get("y").getAsDouble(), json.get("z").getAsDouble(),
                    json.get("yaw").getAsFloat(), json.get("pitch").getAsFloat(), json.get("fov").getAsFloat());
        }

        private static double round(double value) {
            return Math.round(value * 1000) / 1000.0;
        }

        private double[] values() {
            return new double[]{x, y, z, yaw, pitch, fov};
        }
    }

    private CameraPath() {
    }

    /** Adds it in order of time, in place of one that's as good as at the same moment. */
    public static void put(List<Point> path, Point point) {
        path.removeIf(other -> Math.abs(other.at - point.at) < 50);
        path.add(point);
        path.sort(Comparator.comparingInt(Point::at));
    }

    /** Null without points. Before the first and after the last it stays where that one is. */
    public static Point at(List<Point> path, double time) {
        if (path.isEmpty()) return null;
        int next = 0;
        while (next < path.size() && path.get(next).at <= time) next++;
        if (next == 0) return path.getFirst();
        if (next == path.size()) return path.getLast();
        Point from = path.get(next - 1), to = path.get(next);
        double[] a = from.values(), b = to.values();
        double[] before = next > 1 ? path.get(next - 2).values() : null, after = next + 1 < path.size() ? path.get(next + 1).values() : null;
        // The short way round, whichever way the player turned while setting them.
        b[3] = near(b[3], a[3]);
        if (before != null) before[3] = near(before[3], a[3]);
        if (after != null) after[3] = near(after[3], b[3]);
        double span = to.at - from.at, t = (time - from.at) / span;
        double[] out = new double[a.length];
        for (int i = 0; i < out.length; i++) {
            double straight = (b[i] - a[i]) / span;
            double leaving = before == null ? straight : (b[i] - before[i]) / (to.at - path.get(next - 2).at);
            double arriving = after == null ? straight : (after[i] - a[i]) / (path.get(next + 1).at - from.at);
            out[i] = curve(a[i], b[i], calm(leaving, straight) * span, calm(arriving, straight) * span, t);
        }
        return new Point((int) time, out[0], out[1], out[2], (float) out[3], (float) Math.clamp(out[4], -90, 90), (float) out[5]);
    }

    /** Points far apart in time and near in space would swing it past them, so it never leaves one much faster than it has to. */
    private static double calm(double slope, double straight) {
        if (slope * straight <= 0) return 0;
        return Math.signum(slope) * Math.min(Math.abs(slope), 3 * Math.abs(straight));
    }

    private static double curve(double a, double b, double leaving, double arriving, double t) {
        double t2 = t * t, t3 = t2 * t;
        return (2 * t3 - 3 * t2 + 1) * a + (t3 - 2 * t2 + t) * leaving + (3 * t2 - 2 * t3) * b + (t3 - t2) * arriving;
    }

    private static double near(double yaw, double to) {
        return to + Math.IEEEremainder(yaw - to, 360);
    }
}
