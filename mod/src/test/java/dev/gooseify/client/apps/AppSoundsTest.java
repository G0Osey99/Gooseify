package dev.gooseify.client.apps;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;

import static org.junit.jupiter.api.Assertions.assertNull;

class AppSoundsTest {
    @Test
    @DisabledOnOs(OS.WINDOWS)
    void isOnlyForWindows() {
        assertNull(AppSounds.open());
    }
}
