package dev.gooseify.client.module.pvp;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ZoomCurveTest {
    @Test
    void endsExactlyWhereItWasGoing() {
        ZoomCurve curve = new ZoomCurve();
        for (int i = 0; i < 120; i++) curve.advance(4, 1 / 60.0, true);
        assertEquals(4, curve.now());
        for (int i = 0; i < 120; i++) curve.advance(1, 1 / 60.0, true);
        assertEquals(1, curve.now());
    }

    @Test
    void isTheSameAtAnyFrameRate() {
        ZoomCurve slow = new ZoomCurve(), fast = new ZoomCurve();
        for (int i = 0; i < 3; i++) slow.advance(4, 1 / 30.0, true);
        for (int i = 0; i < 100; i++) fast.advance(4, 1 / 1000.0, true);
        assertEquals(slow.now(), fast.now(), 1e-9);
        assertTrue(slow.now() > 1 && slow.now() < 4);
    }

    @Test
    void jumpsWithoutEasing() {
        ZoomCurve curve = new ZoomCurve();
        curve.advance(6, 0, false);
        assertEquals(6, curve.now());
    }

    @Test
    void scrollingStaysInRangeAndComesBack() {
        assertEquals(4, ZoomCurve.scrolled(ZoomCurve.scrolled(4, 1), -1), 1e-9);
        assertEquals(ZoomCurve.MOST, ZoomCurve.scrolled(29, 10));
        assertEquals(ZoomCurve.LEAST, ZoomCurve.scrolled(1.3, -10));
    }
}
