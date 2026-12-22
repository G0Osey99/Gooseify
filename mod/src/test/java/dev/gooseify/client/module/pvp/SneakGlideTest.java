package dev.gooseify.client.module.pvp;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SneakGlideTest {
    @Test
    void goesDownAtOnceAndComesBackOverAFewTicks() {
        SneakGlide glide = new SneakGlide();
        glide.tick(true);
        assertEquals(0, glide.at(0));
        assertEquals(SneakGlide.DROP, glide.at(1));
        glide.tick(false);
        assertEquals(SneakGlide.DROP, glide.at(0));
        assertEquals(SneakGlide.DROP * 0.4f, glide.at(1), 1e-6);
        for (int i = 0; i < 8; i++) glide.tick(false);
        assertEquals(0, glide.at(1));
    }
}
