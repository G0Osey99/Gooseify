package dev.gooseify.client.module.pvp;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TimeChangerTest {
    @Test
    void sixInTheMorningIsTheStartOfTheDay() {
        assertEquals(0, TimeChanger.ticks(6));
        assertEquals(6000, TimeChanger.ticks(12));
        assertEquals(18000, TimeChanger.ticks(0));
        assertEquals(17000, TimeChanger.ticks(23));
    }
}
