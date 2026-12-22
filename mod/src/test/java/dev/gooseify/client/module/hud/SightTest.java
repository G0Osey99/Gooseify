package dev.gooseify.client.module.hud;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SightTest {
    private static final double[] EYE = {0, 1.62, 0};
    /** A player three blocks ahead, with the 0.1 the game adds around whatever it lets you pick. */
    private static final double[] PLAYER = {-0.4, -0.1, 2.6, 0.4, 1.9, 3.4};

    private static double at(double[] look) {
        return Sight.distance(EYE, look, PLAYER);
    }

    @Test
    void straightAheadIsTheNearFace() {
        assertEquals(2.6, at(new double[]{0, 0, 1}), 1e-9);
    }

    @Test
    void lookingDownIsFurther() {
        double down = Math.toRadians(20);
        assertEquals(2.6 / Math.cos(down), at(new double[]{0, -Math.sin(down), Math.cos(down)}), 1e-9);
    }

    @Test
    void entersThroughASideOrTheTop() {
        double[] box = {1, -1, 1, 3, 1, 3};
        double d = Math.sqrt(0.5);
        assertEquals(Math.sqrt(2), Sight.distance(new double[3], new double[]{d, 0, d}, box), 1e-9);
        assertEquals(4, Sight.distance(new double[]{2, 5, 2}, new double[]{0, -1, 0}, box), 1e-9);
    }

    @Test
    void insideIsNothing() {
        assertEquals(0, Sight.distance(new double[]{0, 1, 3}, new double[]{0, 0, 1}, PLAYER));
    }

    @Test
    void aMissIsTheNearestPoint() {
        assertEquals(2.6, at(new double[]{0, 0, -1}), 1e-9);
        assertEquals(2.6, at(new double[]{0, 1, 0}), 1e-9);
        assertEquals(5, Sight.distance(new double[3], new double[]{1, 0, 0}, new double[]{-1, 3, 4, 1, 9, 9}), 1e-9);
    }
}
