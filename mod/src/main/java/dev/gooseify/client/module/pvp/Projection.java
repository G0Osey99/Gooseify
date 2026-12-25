package dev.gooseify.client.module.pvp;

/** Where a point in the world was drawn on the screen, by the two matrices it was drawn with. */
final class Projection {
    /** As OpenGL has them: a column after another. */
    final float[] view = new float[16], lens = new float[16];
    /** Of the last point asked for, in parts of the screen from its top left. */
    float x, y;

    /** False if it's behind the player. px, py, pz: from the camera's own place in the world. */
    boolean find(double px, double py, double pz) {
        double ex = row(view, 0, px, py, pz, 1), ey = row(view, 1, px, py, pz, 1), ez = row(view, 2, px, py, pz, 1), ew = row(view, 3, px, py, pz, 1);
        double w = row(lens, 3, ex, ey, ez, ew);
        if (w < 0.05) return false;
        x = (float) (row(lens, 0, ex, ey, ez, ew) / w + 1) / 2;
        y = (float) (1 - row(lens, 1, ex, ey, ez, ew) / w) / 2;
        return true;
    }

    private static double row(float[] m, int row, double x, double y, double z, double w) {
        return m[row] * x + m[row + 4] * y + m[row + 8] * z + m[row + 12] * w;
    }
}
