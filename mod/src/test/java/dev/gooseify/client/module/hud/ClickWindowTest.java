package dev.gooseify.client.module.hud;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClickWindowTest {
    private final ClickWindow window = new ClickWindow();

    @Test
    void countsOnlyTheLastSecond() {
        assertEquals(0, window.count(5000));
        window.press(5000);
        window.press(5400);
        window.press(5900);
        assertEquals(3, window.count(5999));
        assertEquals(2, window.count(6000));
        assertEquals(1, window.count(6400));
        assertEquals(0, window.count(6900));
    }

    @Test
    void slidesInsteadOfStartingOver() {
        // Ten a second, steadily: it never dips between seconds.
        for (int i = 0; i < 50; i++) {
            window.press(i * 100L);
            if (i >= 10) assertEquals(10, window.count(i * 100L));
        }
    }

    @Test
    void survivesMorePressesThanItHolds() {
        for (int i = 0; i < 1000; i++) window.press(7000);
        assertEquals(256, window.count(7000));
        assertEquals(0, window.count(8000));
        window.press(8100);
        assertEquals(1, window.count(8100));
    }
}
