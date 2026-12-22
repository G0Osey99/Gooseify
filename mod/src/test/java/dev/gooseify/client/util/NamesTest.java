package dev.gooseify.client.util;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NamesTest {
    @BeforeEach
    void hide() {
        Names.replace(Map.of("Gooseling", "You", "cAl_9", "Player 1"));
    }

    @AfterEach
    void show() {
        Names.replace(Map.of());
    }

    @Test
    void replacesWholeNamesOnly() {
        assertEquals("You was killed by Player 1.", Names.shown("Gooseling was killed by cAl_9."));
        assertEquals("[MVP+] You: hi You!", Names.shown("[MVP+] Gooseling: hi Gooseling!"));
        for (String same : new String[]{"Gooselings", "xGooseling", "Gooseling_", "gooseling", "", "hi"}) assertEquals(same, Names.shown(same));
    }

    @Test
    void colourCodesAreNotPartOfAName() {
        assertEquals("\u00a7cYou\u00a7r \u00a7aPlayer 1", Names.shown("\u00a7cGooseling\u00a7r \u00a7acAl_9"));
        assertEquals("Al_9\u00a7", Names.shown("Al_9\u00a7"));
        assertEquals("\u00a7cAl_9", Names.shown("\u00a7cAl_9"));
    }

    @Test
    void doesNothingWhenOff() {
        Names.replace(Map.of());
        String text = "Gooseling";
        assertSame(text, Names.shown(text));
    }

    @Test
    void wordsTheGameUsesStay() {
        assertFalse(Names.canReplace("Red"));
        assertFalse(Names.canReplace("Al"));
        assertFalse(Names.canReplace("NPC [1]"));
        assertTrue(Names.canReplace("Red_1"));
    }
}
