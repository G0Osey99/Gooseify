package dev.gooseify.client.module.hud;

/** How far along a line of sight a box is. */
final class Sight {
    private Sight() {
    }

    /**
     * Distance from the eye to where the look (a unit vector) enters the box, 0 from inside it. If the look misses
     * the box, the distance to its nearest point.
     *
     * @param box the least x, y, z then the greatest
     */
    static double distance(double[] eye, double[] look, double[] box) {
        double enter = 0, leave = Double.POSITIVE_INFINITY, nearest = 0;
        boolean missed = false;
        for (int axis = 0; axis < 3; axis++) {
            double low = box[axis] - eye[axis], high = box[axis + 3] - eye[axis];
            double outside = Math.max(0, Math.max(low, -high));
            nearest += outside * outside;
            if (Math.abs(look[axis]) < 1e-9) {
                missed |= outside > 0;
                continue;
            }
            double a = low / look[axis], b = high / look[axis];
            enter = Math.max(enter, Math.min(a, b));
            leave = Math.min(leave, Math.max(a, b));
        }
        return missed || enter > leave ? Math.sqrt(nearest) : enter;
    }
}
