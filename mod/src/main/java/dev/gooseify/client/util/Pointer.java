package dev.gooseify.client.util;

import org.lwjgl.input.Mouse;

/** Where the mouse is, in pixels from the top left. The test harness can put it somewhere without moving the real one. */
public final class Pointer {
    private static float testX = -1, testY = -1;
    private static boolean testDown;

    private Pointer() {
    }

    public static float x() {
        return testX >= 0 ? testX : Mouse.getX();
    }

    public static float y(int screenHeight) {
        return testX >= 0 ? testY : screenHeight - 1 - Mouse.getY();
    }

    public static boolean leftDown() {
        return testX >= 0 ? testDown : Mouse.isButtonDown(0);
    }

    public static void test(float x, float y, boolean down) {
        testX = x;
        testY = y;
        testDown = down;
    }
}
