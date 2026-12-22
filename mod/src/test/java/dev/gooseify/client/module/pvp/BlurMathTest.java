package dev.gooseify.client.module.pvp;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BlurMathTest {
    @Test
    void twoShortFramesKeepAsMuchAsOneLongOne() {
        float at60 = BlurMath.keep(1 / 60.0, 0.5), at240 = BlurMath.keep(1 / 240.0, 0.5);
        assertEquals(at60, Math.pow(at240, 4), 1e-6);
    }

    @Test
    void strongerKeepsMore() {
        assertTrue(BlurMath.keep(0.01, 1) > BlurMath.keep(0.01, 0.2));
        assertEquals(0, BlurMath.keep(0.01, 0));
        assertTrue(BlurMath.keep(1, 1) < 0.001);
    }
}
