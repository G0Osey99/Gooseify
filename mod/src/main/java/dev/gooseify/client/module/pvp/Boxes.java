package dev.gooseify.client.module.pvp;

import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;

/** Boxes in the world, as lines or faces, added to a buffer the caller has begun. */
public final class Boxes {
    private Boxes() {
    }

    /** Twelve edges, for GL_LINES. */
    static void edges(BufferBuilder buffer, Box b, int argb) {
        for (int i = 0; i < 4; i++) {
            double u = i & 1, v = i >> 1;
            line(buffer, b.minX, mix(b.minY, b.maxY, u), mix(b.minZ, b.maxZ, v), b.maxX, mix(b.minY, b.maxY, u), mix(b.minZ, b.maxZ, v), argb);
            line(buffer, mix(b.minX, b.maxX, u), b.minY, mix(b.minZ, b.maxZ, v), mix(b.minX, b.maxX, u), b.maxY, mix(b.minZ, b.maxZ, v), argb);
            line(buffer, mix(b.minX, b.maxX, u), mix(b.minY, b.maxY, v), b.minZ, mix(b.minX, b.maxX, u), mix(b.minY, b.maxY, v), b.maxZ, argb);
        }
    }

    static void line(BufferBuilder buffer, double x0, double y0, double z0, double x1, double y1, double z1, int argb) {
        vertex(buffer, x0, y0, z0, argb);
        vertex(buffer, x1, y1, z1, argb);
    }

    /** Six faces seen from outside, for GL_QUADS. */
    static void faces(BufferBuilder buffer, Box b, int argb) {
        quad(buffer, argb, b.minX, b.minY, b.minZ, b.minX, b.minY, b.maxZ, b.minX, b.maxY, b.maxZ, b.minX, b.maxY, b.minZ);
        quad(buffer, argb, b.maxX, b.minY, b.maxZ, b.maxX, b.minY, b.minZ, b.maxX, b.maxY, b.minZ, b.maxX, b.maxY, b.maxZ);
        quad(buffer, argb, b.minX, b.minY, b.minZ, b.maxX, b.minY, b.minZ, b.maxX, b.minY, b.maxZ, b.minX, b.minY, b.maxZ);
        quad(buffer, argb, b.minX, b.maxY, b.maxZ, b.maxX, b.maxY, b.maxZ, b.maxX, b.maxY, b.minZ, b.minX, b.maxY, b.minZ);
        quad(buffer, argb, b.maxX, b.minY, b.minZ, b.minX, b.minY, b.minZ, b.minX, b.maxY, b.minZ, b.maxX, b.maxY, b.minZ);
        quad(buffer, argb, b.minX, b.minY, b.maxZ, b.maxX, b.minY, b.maxZ, b.maxX, b.maxY, b.maxZ, b.minX, b.maxY, b.maxZ);
    }

    /** One face of the block whose lowest corner is at x, y, z, seen from outside, for GL_QUADS. */
    public static void face(BufferBuilder buffer, Direction side, double x, double y, double z, int argb) {
        double X = x + 1, Y = y + 1, Z = z + 1;
        switch (side) {
            case WEST -> quad(buffer, argb, x, y, z, x, y, Z, x, Y, Z, x, Y, z);
            case EAST -> quad(buffer, argb, X, y, Z, X, y, z, X, Y, z, X, Y, Z);
            case DOWN -> quad(buffer, argb, x, y, z, X, y, z, X, y, Z, x, y, Z);
            case UP -> quad(buffer, argb, x, Y, Z, X, Y, Z, X, Y, z, x, Y, z);
            case NORTH -> quad(buffer, argb, X, y, z, x, y, z, x, Y, z, X, Y, z);
            case SOUTH -> quad(buffer, argb, x, y, Z, X, y, Z, X, Y, Z, x, Y, Z);
        }
    }

    private static void quad(BufferBuilder buffer, int argb, double... corners) {
        for (int i = 0; i < 12; i += 3) vertex(buffer, corners[i], corners[i + 1], corners[i + 2], argb);
    }

    private static void vertex(BufferBuilder buffer, double x, double y, double z, int argb) {
        buffer.vertex(x, y, z).color(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24).nextVertex();
    }

    private static double mix(double from, double to, double t) {
        return t == 0 ? from : to;
    }
}
