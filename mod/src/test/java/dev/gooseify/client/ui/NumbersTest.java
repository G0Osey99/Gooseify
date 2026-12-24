package dev.gooseify.client.ui;

import org.junit.jupiter.api.Test;

import java.util.function.IntToDoubleFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NumbersTest {
    private static IntToDoubleFunction of(String... words) {
        return i -> Numbers.in(words[i]);
    }

    @Test
    void findsTheNumberInWhatASliderSays() {
        assertEquals(144, Numbers.in("144 FPS"));
        assertEquals(1500, Numbers.in("1,500"));
        assertEquals(0.5, Numbers.in("0,5x"));
        assertEquals(0.125, Numbers.in("0,125"));
        assertEquals(0.5, Numbers.in(".5"));
        assertEquals(-15, Numbers.in("-15%"));
        assertEquals(12, Numbers.in("Far: 12 chunks"));
        assertEquals(Double.NaN, Numbers.in("Unlimited"));
        assertEquals(Double.NaN, Numbers.in(""));
        assertEquals(Double.NaN, Numbers.in("-"));
    }

    @Test
    void writesNumbersAsSomeoneWouldTypeThem() {
        assertEquals("144", Numbers.plain(144));
        assertEquals("0.5", Numbers.plain(0.5));
        assertEquals("0.33", Numbers.plain(1 / 3.0));
    }

    @Test
    void takesTheNearestStep() {
        IntToDoubleFunction tens = i -> i * 10;
        assertEquals(5, Numbers.nearest(52, 11, tens));
        assertEquals(0, Numbers.nearest(-40, 11, tens));
        assertEquals(10, Numbers.nearest(9999, 11, tens));
    }

    /** Typing 0 for Off, or something huge for Unlimited, has to get there. */
    @Test
    void wordsAtTheEndsCountAsTheNextNumber() {
        IntToDoubleFunction frames = of("Off", "5 FPS", "10 FPS", "15 FPS", "Unlimited");
        assertEquals(0, Numbers.nearest(0, 5, frames));
        assertEquals(1, Numbers.nearest(4, 5, frames));
        assertEquals(3, Numbers.nearest(15, 5, frames));
        assertEquals(4, Numbers.nearest(1500, 5, frames));
        assertEquals(-1, Numbers.nearest(5, 3, of("Low", "Medium", "High")));
    }
}
