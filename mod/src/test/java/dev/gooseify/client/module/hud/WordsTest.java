package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Icons;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WordsTest {
    @Test
    void times() {
        assertEquals("0:00", Words.time(0));
        assertEquals("0:09", Words.time(9));
        assertEquals("1:05", Words.time(65));
        assertEquals("59:59", Words.time(3599));
        assertEquals("1:00:00", Words.time(3600));
        assertEquals("27:46:40", Words.time(100_000));
        assertEquals("0:00", Words.time(-3));
    }

    @Test
    void clocks() {
        assertEquals("12:00 AM", Words.clock(0, 0, 0, true, false));
        assertEquals("12:30 PM", Words.clock(12, 30, 0, true, false));
        assertEquals("4:07 PM", Words.clock(16, 7, 5, true, false));
        assertEquals("4:07:05 PM", Words.clock(16, 7, 5, true, true));
        assertEquals("16:07", Words.clock(16, 7, 5, false, false));
        assertEquals("00:07:05", Words.clock(0, 7, 5, false, true));
    }

    @Test
    void romanNumerals() {
        String[] first = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
        for (int i = 0; i < first.length; i++) assertEquals(first[i], Words.roman(i + 1));
        assertEquals("XLIV", Words.roman(44));
        assertEquals("XCIX", Words.roman(99));
        assertEquals("CCLVI", Words.roman(256));
        assertEquals("0", Words.roman(0));
    }

    @Test
    void effectLevels() {
        assertEquals("Speed", Words.effect("Speed", 0));
        assertEquals("Speed II", Words.effect("Speed", 1));
        assertEquals("Resistance CCLVI", Words.effect("Resistance", -1));
    }

    @Test
    void headings() {
        // Minecraft's yaw: 0 is south, 90 west.
        assertEquals("S", Words.compass(Words.heading(0)));
        assertEquals("W", Words.compass(Words.heading(90)));
        assertEquals("N", Words.compass(Words.heading(180)));
        assertEquals("E", Words.compass(Words.heading(-90)));
        assertEquals("SW", Words.compass(Words.heading(45 + 360 * 5)));
        assertEquals("N", Words.compass(Words.heading(-180.5f)));
        assertEquals(350, Words.heading(-190 + 360 * -3), 1e-3);
    }

    @Test
    void shortestTurns() {
        assertEquals(20, Words.turn(350, 10));
        assertEquals(-20, Words.turn(10, 350));
        assertEquals(90, Words.turn(0, 90));
        assertEquals(-90, Words.turn(0, 270));
    }

    @Test
    void keyCaps() {
        assertEquals("LMB", Words.key(-100, null));
        assertEquals("RMB", Words.key(-99, null));
        assertEquals("M4", Words.key(-97, null));
        assertEquals("W", Words.key(17, "W"));
        assertEquals("Shift", Words.key(42, "LSHIFT"));
        assertEquals("Space", Words.key(57, "SPACE"));
        assertEquals("N8", Words.key(72, "NUMPAD8"));
        assertEquals(String.valueOf(Icons.ARROW_UP), Words.key(200, "UP"));
        assertEquals("", Words.key(0, null));
    }
}
