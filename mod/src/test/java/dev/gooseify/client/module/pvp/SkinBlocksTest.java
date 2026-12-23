package dev.gooseify.client.module.pvp;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SkinBlocksTest {
    private final long[] skin = new long[64];

    /** A hat: 8 pixels each way, at 32, 0. Its front is at 40, 8. */
    private List<SkinBlocks.Face> hat(float grow) {
        return SkinBlocks.of(skin, 32, 0, 8, 8, 8, -4, -8, -4, grow);
    }

    private void fill(int u, int v, int width, int height) {
        for (int row = v; row < v + height; row++) for (int c = u; c < u + width; c++) skin[row] |= 1L << c;
    }

    @Test
    void nothingDrawnGivesNothing() {
        assertTrue(hat(0.5f).isEmpty());
    }

    @Test
    void aWholeLayerIsOneBoxLikeMinecrafts() {
        fill(40, 0, 16, 8);
        fill(32, 8, 32, 8);
        List<SkinBlocks.Face> faces = hat(0.5f);
        assertEquals(6, faces.size());
        // What Minecraft's own box has for the front: top right first, then round by the top left.
        assertArrayEquals(new float[]{
                4.5f, -8.5f, -4.5f, 48 / 64f, 8 / 64f,
                -4.5f, -8.5f, -4.5f, 40 / 64f, 8 / 64f,
                -4.5f, 0.5f, -4.5f, 40 / 64f, 16 / 64f,
                4.5f, 0.5f, -4.5f, 48 / 64f, 16 / 64f}, faces.get(4).corners(), 1e-5f);
        // The underside is stored the other way up.
        assertArrayEquals(new float[]{
                4.5f, 0.5f, -4.5f, 56 / 64f, 8 / 64f,
                -4.5f, 0.5f, -4.5f, 48 / 64f, 8 / 64f,
                -4.5f, 0.5f, 4.5f, 48 / 64f, 0,
                4.5f, 0.5f, 4.5f, 56 / 64f, 0}, faces.get(3).corners(), 1e-5f);
    }

    @Test
    void onePixelIsABlockWithoutTheSideAgainstTheHead() {
        fill(43, 11, 1, 1);
        List<SkinBlocks.Face> faces = hat(0);
        assertEquals(5, faces.size());
        for (SkinBlocks.Face face : faces) {
            for (int i = 0; i < 20; i += 5) {
                assertTrue(face.corners()[i] >= -1 && face.corners()[i] <= 0);
                assertTrue(face.corners()[i + 1] >= -5 && face.corners()[i + 1] <= -4);
                assertTrue(face.corners()[i + 2] >= -4 && face.corners()[i + 2] <= -3);
            }
        }
    }

    @Test
    void aCornerIsClosedOnBothSides() {
        // The front's rightmost pixel. The same block shows on the side of the head, which has no pixel of its own there.
        fill(47, 11, 1, 1);
        List<SkinBlocks.Face> faces = hat(0);
        assertEquals(6, faces.size());
        SkinBlocks.Face right = faces.get(0);
        assertEquals(4, right.corners()[0]);
        assertEquals(47.5f / 64, right.corners()[3]);
    }

    @Test
    void neighboursShareNoSide() {
        fill(42, 11, 2, 1);
        assertEquals(1 + 2 * 3, hat(0).size());
    }

    @Test
    void sidesFaceAwayFromTheirBlock() {
        // One block on each side of the head.
        int[][] pixels = {{35, 11}, {43, 11}, {51, 11}, {59, 11}, {43, 3}, {51, 3}};
        for (int[] pixel : pixels) {
            java.util.Arrays.fill(skin, 0);
            fill(pixel[0], pixel[1], 1, 1);
            List<SkinBlocks.Face> faces = hat(0);
            assertEquals(5, faces.size());
            float[] middle = middle(faces);
            for (SkinBlocks.Face face : faces) {
                float[] c = face.corners(), own = middle(List.of(face));
                // As Minecraft works out which way a face looks, for its light.
                float[] a = {c[5] - c[10], c[6] - c[11], c[7] - c[12]}, b = {c[5] - c[0], c[6] - c[1], c[7] - c[2]};
                float[] look = {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
                float away = 0;
                for (int i = 0; i < 3; i++) away += look[i] * (own[i] - middle[i]);
                assertTrue(away > 0, "a side of the block at " + pixel[0] + ", " + pixel[1]);
            }
        }
    }

    private static float[] middle(List<SkinBlocks.Face> faces) {
        float[] sum = new float[3];
        for (SkinBlocks.Face face : faces) for (int i = 0; i < 20; i++) if (i % 5 < 3) sum[i % 5] += face.corners()[i] / (4 * faces.size());
        return sum;
    }
}
