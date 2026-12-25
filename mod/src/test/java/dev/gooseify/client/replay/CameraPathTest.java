package dev.gooseify.client.replay;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CameraPathTest {
    private static CameraPath.Point point(int at, double x, float yaw) {
        return new CameraPath.Point(at, x, 0, 0, yaw, 0, 70);
    }

    @Test
    void itGoesThroughEveryPoint() {
        List<CameraPath.Point> path = new ArrayList<>();
        assertNull(CameraPath.at(path, 0));
        for (int i : new int[]{2, 0, 3, 1}) CameraPath.put(path, point(i * 1000, i * i, i * 20));
        for (int i = 0; i < 4; i++) {
            assertEquals(i * i, CameraPath.at(path, i * 1000).x(), 1e-6);
            assertEquals(i * 20, CameraPath.at(path, i * 1000).yaw(), 1e-3);
        }
        assertEquals(0, CameraPath.at(path, -500).x(), 1e-6);
        assertEquals(9, CameraPath.at(path, 99_000).x(), 1e-6);
        double before = 0;
        for (int t = 0; t <= 3000; t += 50) {
            double x = CameraPath.at(path, t).x();
            assertTrue(x >= before - 0.05 && x - before < 0.6, "a jump at " + t);
            before = x;
        }
    }

    @Test
    void aPointAtTheSameTimeTakesThePlaceOfTheOther() {
        List<CameraPath.Point> path = new ArrayList<>();
        CameraPath.put(path, point(1000, 1, 0));
        CameraPath.put(path, point(1000, 2, 0));
        assertEquals(1, path.size());
        assertEquals(2, path.getFirst().x());
    }

    @Test
    void itTurnsTheShortWayRound() {
        List<CameraPath.Point> path = new ArrayList<>();
        CameraPath.put(path, point(0, 0, 170));
        CameraPath.put(path, point(1000, 0, -170));
        float yaw = CameraPath.at(path, 500).yaw();
        assertEquals(180, Math.abs(Math.IEEEremainder(yaw, 360)), 0.5);
    }
}
