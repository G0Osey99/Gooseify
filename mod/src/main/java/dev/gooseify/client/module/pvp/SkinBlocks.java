package dev.gooseify.client.module.pvp;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns one part of a skin's outer layer into blocks, one for each pixel that isn't see-through. The part is a box of
 * w by h by d pixels; a block sits on its surface and is filled when any of its outer faces has a pixel. Sides that
 * face the body or another block are left out, and neighbouring pixels that need no sides become one face.
 */
final class SkinBlocks {
    /** Four corners in the order and turn Minecraft's own model boxes have, each x, y, z, u, v. */
    record Face(float[] corners) {
    }

    // As Minecraft orders the faces of a model box.
    private static final int RIGHT = 0, LEFT = 1, TOP = 2, BOTTOM = 3, FRONT = 4, BACK = 5;
    private static final int[][] TOWARDS = {{1, 0, 0}, {-1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};
    /** When a block has several outer pixels, its other sides take their colour from the first of these. */
    private static final int[] COLOUR_FROM = {FRONT, RIGHT, LEFT, BACK, TOP, BOTTOM};
    static final int SIZE = 64;

    private final long[] rows;
    private final int u, v, w, h, d;
    private final float x, y, z, grow;
    private final List<Face> faces = new ArrayList<>();

    /** One bit for each pixel, a long for each row. */
    private SkinBlocks(long[] rows, int u, int v, int w, int h, int d, float x, float y, float z, float grow) {
        this.rows = rows;
        this.u = u;
        this.v = v;
        this.w = w;
        this.h = h;
        this.d = d;
        this.x = x;
        this.y = y;
        this.z = z;
        this.grow = grow;
    }

    /**
     * @param u    where the part starts on the skin, and v
     * @param x    the part's lowest corner on the body, and y and z
     * @param grow how far the blocks stand out from the body, in pixels
     */
    static List<Face> of(long[] rows, int u, int v, int w, int h, int d, float x, float y, float z, float grow) {
        SkinBlocks blocks = new SkinBlocks(rows, u, v, w, h, d, x, y, z, grow);
        for (int side = 0; side < 6; side++) blocks.outside(side);
        blocks.edges();
        return blocks.faces;
    }

    private static boolean solid(long[] rows, int u, int v) {
        return (rows[v] >>> u & 1) != 0;
    }

    private int columns(int side) {
        return side == RIGHT || side == LEFT ? d : w;
    }

    private int lines(int side) {
        return side == TOP || side == BOTTOM ? d : h;
    }

    private int startU(int side) {
        return u + switch (side) {
            case RIGHT, BOTTOM -> d + w;
            case LEFT -> 0;
            case BACK -> d + w + d;
            default -> d;
        };
    }

    private int startV(int side) {
        return side == TOP || side == BOTTOM ? v : v + d;
    }

    /** The block behind a pixel of a side. */
    private int[] block(int side, int column, int line) {
        return switch (side) {
            case RIGHT -> new int[]{w - 1, line, column};
            case LEFT -> new int[]{0, line, d - 1 - column};
            case TOP -> new int[]{column, 0, d - 1 - line};
            case BOTTOM -> new int[]{column, h - 1, d - 1 - line};
            case FRONT -> new int[]{column, line, 0};
            default -> new int[]{w - 1 - column, line, d - 1};
        };
    }

    /** A block's pixel on a side, as u and v on the skin, or null if it isn't on that side. */
    private int[] pixel(int side, int bx, int by, int bz) {
        int column, line;
        switch (side) {
            case RIGHT -> { if (bx != w - 1) return null; column = bz; line = by; }
            case LEFT -> { if (bx != 0) return null; column = d - 1 - bz; line = by; }
            case TOP -> { if (by != 0) return null; column = bx; line = d - 1 - bz; }
            case BOTTOM -> { if (by != h - 1) return null; column = bx; line = d - 1 - bz; }
            case FRONT -> { if (bz != 0) return null; column = bx; line = by; }
            default -> { if (bz != d - 1) return null; column = w - 1 - bx; line = by; }
        }
        return new int[]{startU(side) + column, startV(side) + line};
    }

    /** The pixel a block takes its colour from, or null if the block is empty. */
    private int[] colour(int bx, int by, int bz) {
        for (int side : COLOUR_FROM) {
            int[] pixel = pixel(side, bx, by, bz);
            if (pixel != null && solid(rows, pixel[0], pixel[1])) return pixel;
        }
        return null;
    }

    private void outside(int side) {
        int columns = columns(side), lines = lines(side), fromU = startU(side), fromV = startV(side);
        boolean[][] done = new boolean[lines][columns];
        for (int line = 0; line < lines; line++) {
            for (int column = 0; column < columns; column++) {
                if (done[line][column]) continue;
                int[] from = block(side, column, line);
                if (!solid(rows, fromU + column, fromV + line)) {
                    int[] colour = colour(from[0], from[1], from[2]);
                    if (colour != null) plain(side, from[0], from[1], from[2], colour);
                    continue;
                }
                int right = column + 1, below = line + 1;
                while (right < columns && !done[line][right] && solid(rows, fromU + right, fromV + line)) right++;
                while (below < lines && whole(done[below], column, right, fromU, fromV + below)) below++;
                for (int l = line; l < below; l++) for (int c = column; c < right; c++) done[l][c] = true;
                int[] to = block(side, right - 1, below - 1);
                float u1 = fromU + column, u2 = fromU + right, v1 = fromV + line, v2 = fromV + below;
                // Minecraft has this one the other way up.
                if (side == BOTTOM) add(side, from, to, u1, v2, u2, v1);
                else add(side, from, to, u1, v1, u2, v2);
            }
        }
    }

    private boolean whole(boolean[] done, int from, int to, int fromU, int v) {
        for (int c = from; c < to; c++) if (done[c] || !solid(rows, fromU + c, v)) return false;
        return true;
    }

    /** The sides of blocks next to a gap. */
    private void edges() {
        for (int bx = 0; bx < w; bx++) {
            for (int by = 0; by < h; by++) {
                for (int bz = 0; bz < d; bz++) {
                    if (!surface(bx, by, bz)) continue;
                    int[] colour = colour(bx, by, bz);
                    if (colour == null) continue;
                    for (int side = 0; side < 6; side++) {
                        int nx = bx + TOWARDS[side][0], ny = by + TOWARDS[side][1], nz = bz + TOWARDS[side][2];
                        if (nx < 0 || ny < 0 || nz < 0 || nx >= w || ny >= h || nz >= d) continue;
                        if (surface(nx, ny, nz) && colour(nx, ny, nz) == null) plain(side, bx, by, bz, colour);
                    }
                }
            }
        }
    }

    private boolean surface(int bx, int by, int bz) {
        return bx == 0 || by == 0 || bz == 0 || bx == w - 1 || by == h - 1 || bz == d - 1;
    }

    /** One side of one block, all in the middle of one pixel. */
    private void plain(int side, int bx, int by, int bz, int[] colour) {
        int[] block = {bx, by, bz};
        add(side, block, block, colour[0] + 0.5f, colour[1] + 0.5f, colour[0] + 0.5f, colour[1] + 0.5f);
    }

    private void add(int side, int[] a, int[] b, float u1, float v1, float u2, float v2) {
        float x1 = at(x, w, Math.min(a[0], b[0])), x2 = at(x, w, Math.max(a[0], b[0]) + 1);
        float y1 = at(y, h, Math.min(a[1], b[1])), y2 = at(y, h, Math.max(a[1], b[1]) + 1);
        float z1 = at(z, d, Math.min(a[2], b[2])), z2 = at(z, d, Math.max(a[2], b[2]) + 1);
        u1 /= SIZE;
        u2 /= SIZE;
        v1 /= SIZE;
        v2 /= SIZE;
        faces.add(new Face(switch (side) {
            case RIGHT -> new float[]{x2, y1, z2, u2, v1, x2, y1, z1, u1, v1, x2, y2, z1, u1, v2, x2, y2, z2, u2, v2};
            case LEFT -> new float[]{x1, y1, z1, u2, v1, x1, y1, z2, u1, v1, x1, y2, z2, u1, v2, x1, y2, z1, u2, v2};
            case TOP -> new float[]{x2, y1, z2, u2, v1, x1, y1, z2, u1, v1, x1, y1, z1, u1, v2, x2, y1, z1, u2, v2};
            case BOTTOM -> new float[]{x2, y2, z1, u2, v1, x1, y2, z1, u1, v1, x1, y2, z2, u1, v2, x2, y2, z2, u2, v2};
            case FRONT -> new float[]{x2, y1, z1, u2, v1, x1, y1, z1, u1, v1, x1, y2, z1, u1, v2, x2, y2, z1, u2, v2};
            default -> new float[]{x1, y1, z2, u2, v1, x2, y1, z2, u1, v1, x2, y2, z2, u1, v2, x1, y2, z2, u2, v2};
        }));
    }

    private float at(float start, int pixels, int step) {
        return start - grow + step * (pixels + 2 * grow) / pixels;
    }
}
