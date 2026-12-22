package dev.gooseify.client.module.pvp;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LatchTest {
    private final Latch latch = new Latch();

    @Test
    void aTapHoldsUntilTheNextTap() {
        latch.press(0);
        latch.watch(false, 100, true);
        assertTrue(latch.held());
        latch.watch(false, 90_000, true);
        assertTrue(latch.held());
        latch.press(100_000);
        latch.watch(false, 100_050, true);
        assertFalse(latch.held());
    }

    @Test
    void aLongPressLetsGoWithTheKey() {
        latch.press(0);
        latch.watch(true, 1000, true);
        assertTrue(latch.held());
        latch.watch(false, 1050, true);
        assertFalse(latch.held());
    }

    @Test
    void aLongPressStaysWhenHoldingIsOff() {
        latch.press(0);
        latch.watch(false, 1000, false);
        assertTrue(latch.held());
    }

    @Test
    void holdingTheKeyToStopAlsoStops() {
        latch.set(true);
        latch.press(0);
        latch.watch(false, 1000, true);
        assertFalse(latch.held());
    }
}
