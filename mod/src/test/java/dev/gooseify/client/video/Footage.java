package dev.gooseify.client.video;

import java.util.Random;

/** Pictures that move about like a game: a rough texture that pans and turns, things flying across it, some noise, and a cut. */
final class Footage {
    final int width, height;
    private final int[] texture = new int[256 * 256];

    Footage(int width, int height) {
        this.width = width;
        this.height = height;
        Random r = new Random(5);
        for (int y = 0; y < 256; y++)
            for (int x = 0; x < 256; x++) {
                // Blocks of 4 pixels, and larger ones of another colour, as in the game.
                if (x % 4 == 0 && y % 4 == 0) texture[y * 256 + x] = ((x / 32 + y / 32) % 2 == 0 ? 0x4c7a34 : 0x7d6148) + r.nextInt(24) * 0x010101;
                else texture[y * 256 + x] = texture[(y & ~3) * 256 + (x & ~3)];
            }
    }

    int[] frame(int i) {
        int[] out = new int[width * height];
        Random noise = new Random(i);
        boolean cut = i >= 23;
        double turn = cut ? 0.3 : 0.004 * i, sin = Math.sin(turn), cos = Math.cos(turn), sx = 2.3 * i, sy = 0.7 * i + (cut ? 100 : 0);
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                int tx = (int) Math.floor(x * cos - y * sin + sx) & 255, ty = (int) Math.floor(x * sin + y * cos + sy) & 255, c = texture[ty * 256 + tx];
                // Sky above, which gets lighter further down.
                if (y < height / 4) c = 0x78a7ff + y / 2 * 0x010100;
                if (y > height * 3 / 4 && x < width / 3) c += (noise.nextInt(16)) * 0x010101;
                out[y * width + x] = 0xff000000 | c;
            }
        for (int k = 0; k < 6; k++) {
            int cx = (k * 37 + i * (3 + k)) % width, cy = (k * 23 + i * i / 9) % height;
            for (int y = cy; y < Math.min(height, cy + 7); y++)
                for (int x = cx; x < Math.min(width, cx + 7); x++) out[y * width + x] = k % 2 == 0 ? 0xffff3020 : 0xfff8f0c0;
        }
        return out;
    }
}
