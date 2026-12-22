package dev.gooseify.client.hypixel;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class DpapiTest {
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void comesBackAsItWas() throws Exception {
        byte[] key = "not-a-real-key".getBytes(StandardCharsets.UTF_8);
        byte[] locked = Dpapi.protect(key);
        assertFalse(new String(locked, StandardCharsets.ISO_8859_1).contains("not-a-real-key"));
        assertArrayEquals(key, Dpapi.unprotect(locked));
    }
}
