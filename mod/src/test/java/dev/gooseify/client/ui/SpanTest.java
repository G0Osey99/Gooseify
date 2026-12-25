package dev.gooseify.client.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpanTest {
    private static final int GAME = 15 * 60_000;
    private final Span span = new Span(GAME);

    @Test
    void whatIsUnderTheMouseStaysThere() {
        double before = span.at(0.3f);
        span.zoom(0.3f, 5);
        assertEquals(before, span.at(0.3f), 1);
        assertFalse(span.isAll());
        span.zoom(0.3f, -3);
        assertEquals(before, span.at(0.3f), 1);
    }

    @Test
    void itGoesFromFiveSecondsToAllOfIt() {
        span.zoom(0.5f, 1000);
        assertEquals(Span.LEAST, span.shown(), 0.01);
        span.zoom(0.9f, -1000);
        assertTrue(span.isAll());
        assertEquals(0, span.from(), 0.01);
        assertEquals(0.5f, span.of(GAME / 2.0), 0.0001f);
    }

    @Test
    void neverPastTheEnds() {
        span.zoom(0.5f, 6);
        span.move(-GAME);
        assertEquals(0, span.from(), 0.01);
        span.move(GAME * 2.0);
        assertEquals(GAME, span.from() + span.shown(), 0.01);
        assertEquals(GAME, span.at(1), 0.01);
    }

    @Test
    void turnsThePageOnlyWhenItHasTo() {
        span.zoom(0, 10);
        double from = span.from();
        span.follow(from + span.shown() / 2);
        assertEquals(from, span.from(), 0.01);
        span.follow(from + span.shown() * 1.5);
        assertTrue(span.of(from + span.shown() * 1.5) > 0 && span.of(from + span.shown() * 1.5) < 0.1);
        span.follow(GAME);
        assertEquals(1, span.of(GAME), 0.001);
    }

    @Test
    void aShortOneCanNotBeZoomed() {
        Span tiny = new Span(2000);
        tiny.zoom(0.5f, 10);
        assertTrue(tiny.isAll());
    }
}
