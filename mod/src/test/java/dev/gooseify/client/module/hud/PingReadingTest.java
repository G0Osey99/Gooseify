package dev.gooseify.client.module.hud;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PingReadingTest {
    private final PingReading reading = new PingReading();

    @Test
    void nothingKnownIsNothingShown() {
        reading.update(-1, -1, false);
        assertEquals(-1, reading.figure());
        reading.update(0, 0, false);
        assertEquals(-1, reading.figure());
        assertFalse(reading.live());
    }

    @Test
    void thePlayerListComesFirst() {
        reading.update(43, 90, false);
        assertEquals(43, reading.figure());
        assertTrue(reading.live());
    }

    @Test
    void hypixelsStandInsAreNotPings() {
        reading.update(43, 90, true);
        reading.update(1, 90, true);
        assertEquals(43, reading.figure());
        assertFalse(reading.live());
        reading.update(0, 90, true);
        assertEquals(43, reading.figure());
    }

    @Test
    void oneIsAPingAnywhereElse() {
        reading.update(1, -1, false);
        assertEquals(1, reading.figure());
        assertTrue(reading.live());
    }

    @Test
    void theServerListsOwnMeasureFillsInUntilThereIsBetter() {
        reading.update(1, 61, true);
        assertEquals(61, reading.figure());
        assertFalse(reading.live());
        reading.update(48, 61, true);
        assertEquals(48, reading.figure());
    }

    @Test
    void anotherConnectionStartsAgain() {
        reading.update(43, -1, true);
        reading.clear();
        reading.update(1, -1, true);
        assertEquals(-1, reading.figure());
    }
}
