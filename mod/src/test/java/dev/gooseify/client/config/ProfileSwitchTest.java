package dev.gooseify.client.config;

import org.junit.jupiter.api.Test;

import static dev.gooseify.core.stats.GameMode.BEDWARS;
import static dev.gooseify.core.stats.GameMode.DUELS;
import static dev.gooseify.core.stats.GameMode.SKYWARS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfileSwitchTest {
    private final ProfileSwitch by = new ProfileSwitch();

    @Test
    void goesThereAndBack() {
        by.choose(BEDWARS, "Beds");
        assertNull(by.next(null, "Mine"));
        assertEquals("Beds", by.next(BEDWARS, "Mine"));
        assertNull(by.next(BEDWARS, "Beds"));
        assertEquals("Mine", by.next(null, "Beds"));
        assertNull(by.next(null, "Mine"));
    }

    @Test
    void anotherGameRemembersTheFirst() {
        by.choose(BEDWARS, "Beds");
        by.choose(DUELS, "Duels");
        by.next(BEDWARS, "Mine");
        assertEquals("Duels", by.next(DUELS, "Beds"));
        assertEquals("Mine", by.next(SKYWARS, "Duels"));
        assertNull(by.next(null, "Mine"));
    }

    @Test
    void onePickedByHandStays() {
        by.choose(BEDWARS, "Beds");
        by.next(BEDWARS, "Mine");
        assertNull(by.next(BEDWARS, "Other"));
        assertEquals("Other", by.lasting("Other"));
        assertNull(by.next(null, "Other"));
        assertEquals("Beds", by.next(BEDWARS, "Other"));
    }

    @Test
    void theOneInUseIsLeftAlone() {
        by.choose(BEDWARS, "Mine");
        assertNull(by.next(BEDWARS, "Mine"));
        assertNull(by.next(null, "Mine"));
    }

    @Test
    void aChoiceCountsInTheGameBeingPlayed() {
        assertNull(by.next(BEDWARS, "Mine"));
        by.choose(BEDWARS, "Beds");
        assertEquals("Beds", by.next(BEDWARS, "Mine"));
        by.choose(BEDWARS, null);
        assertTrue(by.any());
        assertEquals("Mine", by.next(BEDWARS, "Beds"));
        assertFalse(by.any());
    }

    /** Closing the game in the middle of a match shouldn't leave the player in that game's profile. */
    @Test
    void theNextStartIsWithThePlayersOwn() {
        by.choose(BEDWARS, "Beds");
        by.next(BEDWARS, "Mine");
        assertEquals("Mine", by.lasting("Beds"));
        by.next(null, "Beds");
        assertEquals("Mine", by.lasting("Mine"));
    }

    @Test
    void followsNewNamesAndDeletedOnes() {
        by.choose(BEDWARS, "Beds");
        by.next(BEDWARS, "Mine");
        by.renamed("Beds", "Sleepy");
        assertEquals("Sleepy", by.chosen(BEDWARS));
        assertEquals("Mine", by.next(null, "Sleepy"));
        by.next(BEDWARS, "Mine");
        by.deleted("Mine");
        assertNull(by.next(null, "Sleepy"));
        by.deleted("Sleepy");
        assertNull(by.chosen(BEDWARS));
    }
}
