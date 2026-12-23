package dev.gooseify.client.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class NewWorldTest {
    @Test
    void aSeedGivesTheWorldMinecraftWould() {
        assertEquals(42, NewWorldScreen.seed("42"));
        assertEquals(-7, NewWorldScreen.seed("-7"));
        assertEquals("goose".hashCode(), NewWorldScreen.seed("goose"));
    }

    @Test
    void noSeedIsARandomOne() {
        assertNotEquals(NewWorldScreen.seed(""), NewWorldScreen.seed(""));
        assertNotEquals(0, NewWorldScreen.seed("0"));
    }

    @Test
    void aFolderHasNoCharactersThatFilesCant() {
        assertEquals("My_World_", NewWorldScreen.folder(" My/World? "));
        assertEquals("World", NewWorldScreen.folder("  "));
    }
}
