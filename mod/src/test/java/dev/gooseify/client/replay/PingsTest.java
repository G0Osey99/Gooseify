package dev.gooseify.client.replay;

import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PingsTest {
    private static final UUID WHO = new UUID(1, 2);
    private final Pings pings = new Pings();

    /** Hits on someone who runs past, by someone who aims well enough. */
    private void hits(int count, double late, double speed) {
        Random random = new Random(8);
        for (int i = 0; i < count; i++) {
            double way = random.nextBoolean() ? speed : -speed, aim = random.nextGaussian() * 4;
            pings.hit(WHO, by -> (by - late) * way + aim);
        }
    }

    @Test
    void nobodyKnowsBeforeTheFirstHit() {
        assertEquals(0, pings.of(WHO, false));
    }

    @Test
    void findsHowLateTheySawThem() {
        // A player who sprints past three blocks away is a tenth of a degree further every millisecond.
        hits(30, 100, 0.1);
        assertEquals(100, pings.of(WHO, false), 15);
        assertEquals(0, pings.of(new UUID(3, 4), false));
    }

    @Test
    void lessThanThoughtToo() {
        hits(30, -50, 0.1);
        assertEquals(-50, pings.of(WHO, false), 15);
    }

    @Test
    void whoeverStandsStillSaysNothing() {
        hits(100, 200, 0);
        assertEquals(0, pings.of(WHO, true), 5);
    }

    @Test
    void someoneElsesHitSaysNothing() {
        pings.hit(WHO, by -> 120);
        pings.hit(WHO, by -> Double.NaN);
        assertEquals(0, pings.of(WHO, false));
    }
}
