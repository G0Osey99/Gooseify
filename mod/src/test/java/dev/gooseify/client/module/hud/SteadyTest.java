package dev.gooseify.client.module.hud;

import dev.gooseify.client.util.ItemIcon;
import dev.gooseify.client.util.Steady;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The parts of the shared helpers that keep a HUD still and sharp. */
class SteadyTest {
    private final Steady steady = new Steady();

    @Test
    void growsAtOnceAndShrinksLater() {
        assertEquals(20, steady.hold(20, 1000));
        assertEquals(30, steady.hold(30, 1100));
        assertEquals(30, steady.hold(20, 1200));
        assertEquals(30, steady.hold(20, 4000));
        assertEquals(20, steady.hold(20, 4200));
    }

    @Test
    void neverMovesWhileTheWidthGoesBackAndForth() {
        steady.hold(30, 0);
        for (int t = 100; t < 20_000; t += 100) assertEquals(30, steady.hold(t % 1000 == 0 ? 30 : 20, t));
    }

    @Test
    void shrinksToTheWidestItSawMeanwhile() {
        steady.hold(40, 0);
        steady.hold(20, 1000);
        steady.hold(30, 2000);
        assertEquals(30, steady.hold(20, 3100));
    }

    @Test
    void itemsAreDrawnAtWholeMultiplesOfTheirPixels() {
        assertEquals(16, ItemIcon.pixels(20));
        assertEquals(32, ItemIcon.pixels(30));
        assertEquals(32, ItemIcon.pixels(40));
        // A little over its cell sooner than a third smaller than it. The rows have room for that.
        assertEquals(64, ItemIcon.pixels(60));
        // Unless that would be much too small beside the text.
        assertEquals(25, ItemIcon.pixels(25));
        assertEquals(10, ItemIcon.pixels(10));
    }
}
