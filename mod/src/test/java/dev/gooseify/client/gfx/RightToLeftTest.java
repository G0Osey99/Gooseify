package dev.gooseify.client.gfx;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class RightToLeftTest {
    @Test
    void hebrewIsTurnedAround() {
        assertEquals("\u05dd\u05d5\u05dc\u05e9", RightToLeft.shown("\u05e9\u05dc\u05d5\u05dd"));
    }

    @Test
    void arabicLettersAreJoined() {
        // Beh, alef, beh: the first starts a pair, the second ends it, the last stands alone.
        assertEquals("\ufe8f\ufe8e\ufe91", RightToLeft.shown("\u0628\u0627\u0628"));
    }

    @Test
    void otherWritingIsLeftAlone() {
        String text = "Musik & Ger\u00e4usche \u4e16\u754c";
        assertSame(text, RightToLeft.shown(text));
    }
}
