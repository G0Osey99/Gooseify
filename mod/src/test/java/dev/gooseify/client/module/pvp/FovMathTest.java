package dev.gooseify.client.module.pvp;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FovMathTest {
    /** The same sum Minecraft does, with nothing turned down. */
    private static double vanilla(boolean flying, double speed, float walk, float pull) {
        return (flying ? 1.1 : 1) * (speed / walk + 1) / 2 * (1 - pull * 0.15);
    }

    @Test
    void keepingEverythingIsVanilla() {
        assertEquals(vanilla(false, 0.13, 0.1f, 0), FovMath.modifier(false, true, 0.13, 0.1f, 0, 1, 1, 1, 1), 1e-5);
        assertEquals(vanilla(true, 0.1872, 0.1f, 0.5f), FovMath.modifier(true, true, 0.1872, 0.1f, 0.5f, 1, 1, 1, 1), 1e-5);
    }

    @Test
    void keepingNothingIsStill() {
        assertEquals(1, FovMath.modifier(true, true, 0.1872, 0.1f, 1, 0, 0, 0, 0), 1e-6);
    }

    @Test
    void eachPartIsItsOwn() {
        assertEquals(1.15, FovMath.modifier(false, true, 0.13, 0.1f, 0, 1, 0, 0, 0), 1e-5);
        assertEquals(1.2, FovMath.modifier(false, false, 0.14, 0.1f, 0, 0, 1, 0, 0), 1e-5);
        assertEquals(0.85, FovMath.modifier(false, false, 0.1, 0.1f, 1, 0, 0, 1, 0), 1e-5);
    }

    @Test
    void survivesNoWalkSpeed() {
        assertEquals(1, FovMath.modifier(false, true, 0.13, 0, 0, 1, 1, 1, 1));
    }
}
