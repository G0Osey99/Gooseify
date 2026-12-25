package dev.gooseify.client.module.hud;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HitTrackerTest {
    private static final int THEM = 7, OTHER = 8;

    private final HitTracker hits = new HitTracker();

    private void land(int id, double distance, long at) {
        hits.attacked(id, distance, at);
        assertTrue(hits.hurt(id, at + 50));
    }

    @Test
    void aClickAloneIsNotAHit() {
        hits.attacked(THEM, 2.5, 1000);
        assertEquals(0, hits.combo(1100));
        assertTrue(Double.isNaN(hits.distance(1100)));
    }

    @Test
    void countsHitsInARow() {
        land(THEM, 2.5, 1000);
        land(THEM, 2.9, 1500);
        land(THEM, 3.0, 2000);
        assertEquals(3, hits.combo(2100));
        assertEquals(3.0, hits.distance(2100));
    }

    @Test
    void clicksWhileTheyCannotBeHurtAreOneHit() {
        // Ten clicks a second at someone who can be hurt twice a second.
        hits.attacked(THEM, 2.1, 1000);
        hits.attacked(THEM, 2.2, 1100);
        hits.attacked(THEM, 2.3, 1200);
        assertTrue(hits.hurt(THEM, 1250));
        assertEquals(2.1, hits.distance(1250));
        // Someone else hurts them before the player clicks again.
        assertFalse(hits.hurt(THEM, 1750));
        assertEquals(1, hits.combo(1750));
    }

    @Test
    void clicksAfterTheAnswerDoNotTakeSomeoneElsesHit() {
        land(THEM, 2.5, 1000);
        hits.attacked(THEM, 2.6, 1100);
        hits.attacked(THEM, 2.7, 1300);
        assertFalse(hits.hurt(THEM, 1800));
        assertEquals(1, hits.combo(1800));
        // Once they can be hurt again it counts as always.
        land(THEM, 2.8, 1900);
        assertEquals(2, hits.combo(2000));
    }

    @Test
    void someoneElsesHitDoesNotCount() {
        assertFalse(hits.hurt(THEM, 1000));
        hits.attacked(THEM, 2.5, 1000);
        assertFalse(hits.hurt(OTHER, 1050));
        assertEquals(0, hits.combo(1050));
    }

    @Test
    void anAnswerThatComesTooLateDoesNotCount() {
        hits.attacked(THEM, 2.5, 1000);
        assertFalse(hits.hurt(THEM, 1000 + HitTracker.ANSWER + 1));
        hits.attacked(THEM, 2.5, 5000);
        assertTrue(hits.hurt(THEM, 5000 + HitTracker.ANSWER));
    }

    @Test
    void beingHitEndsItButKeepsTheReach() {
        land(THEM, 2.5, 1000);
        land(THEM, 2.7, 1500);
        hits.selfHurt();
        assertEquals(0, hits.combo(1600));
        assertEquals(2.7, hits.distance(1600));
        land(THEM, 2.5, 2000);
        assertEquals(1, hits.combo(2100));
    }

    @Test
    void anotherTargetStartsOver() {
        land(THEM, 2.5, 1000);
        land(THEM, 2.5, 1500);
        land(OTHER, 2.5, 2000);
        assertEquals(1, hits.combo(2100));
    }

    @Test
    void bothGoAwayAfterAWhile() {
        land(THEM, 2.5, 1000);
        long hit = 1050;
        assertEquals(1, hits.combo(hit + HitTracker.COMBO_LASTS));
        assertEquals(0, hits.combo(hit + HitTracker.COMBO_LASTS + 1));
        assertEquals(2.5, hits.distance(hit + HitTracker.REACH_LASTS));
        assertTrue(Double.isNaN(hits.distance(hit + HitTracker.REACH_LASTS + 1)));
        // And a late hit starts at one.
        land(THEM, 2.5, 9000);
        assertEquals(1, hits.combo(9100));
    }

    @Test
    void clearForgetsEverything() {
        land(THEM, 2.5, 1000);
        hits.attacked(THEM, 2.5, 1600);
        hits.clear();
        assertEquals(0, hits.combo(1700));
        assertTrue(Double.isNaN(hits.distance(1700)));
        assertFalse(hits.hurt(THEM, 1700));
    }
}
