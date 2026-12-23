package dev.gooseify.client.module.pvp;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TntTimerTest {
    @Test
    void countsDownFromTheFuse() {
        assertEquals("4.0", TntTimer.text(80, 0, 4));
        assertEquals("2.0", TntTimer.text(40, 0, 4));
        assertEquals("0.5", TntTimer.text(10, 0, 4));
        assertNull(TntTimer.text(0, 0, 4));
    }

    @Test
    void aServerWithAShorterFuse() {
        assertEquals("2.6", TntTimer.text(80, 0, 2.6));
        assertEquals("0.1", TntTimer.text(30, 0, 2.6));
        assertNull(TntTimer.text(28, 0, 2.6));
    }
}
