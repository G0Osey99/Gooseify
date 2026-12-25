package dev.gooseify.client.video;

/** One picture to encode, as BT.709 limited range 4:2:0, filled out to whole macroblocks. */
final class Source {
    final int width, height, w, h;
    final byte[] y, u, v;

    Source(int width, int height) {
        this.width = width;
        this.height = height;
        w = width + 15 & ~15;
        h = height + 15 & ~15;
        y = new byte[w * h];
        u = new byte[w * h / 4];
        v = new byte[w * h / 4];
    }

    void take(int[] argb) {
        for (int row = 0; row < height; row++) {
            luma(argb, row * width, row * w);
            fill(y, row * w + width, w - width);
        }
        for (int row = 0; row < height / 2; row++) {
            chroma(argb, row * 2 * width, row * w / 2);
            fill(u, row * w / 2 + width / 2, (w - width) / 2);
            fill(v, row * w / 2 + width / 2, (w - width) / 2);
        }
        for (int row = height; row < h; row++) System.arraycopy(y, (height - 1) * w, y, row * w, w);
        for (int row = height / 2; row < h / 2; row++) {
            System.arraycopy(u, (height / 2 - 1) * w / 2, u, row * w / 2, w / 2);
            System.arraycopy(v, (height / 2 - 1) * w / 2, v, row * w / 2, w / 2);
        }
    }

    private static void fill(byte[] plane, int at, int count) {
        for (int i = 0; i < count; i++) plane[at + i] = plane[at - 1];
    }

    /** 0.2126 R + 0.7152 G + 0.0722 B, squeezed into 16 to 235. */
    private void luma(int[] argb, int from, int to) {
        for (int x = 0; x < width; x++) {
            int c = argb[from + x];
            y[to + x] = (byte) ((c >> 16 & 255) * 11966 + (c >> 8 & 255) * 40254 + (c & 255) * 4064 + (16 << 16) + 32768 >> 16);
        }
    }

    /** Chroma samples sit on the left one of each pair of pixels, so three pixels across make one, weighted 1 2 1. */
    private void chroma(int[] argb, int from, int to) {
        for (int x = 0; x < width; x += 2) {
            int l = from + Math.max(x - 1, 0), m = from + x, r = m + 1;
            int a = argb[l], b = argb[m], c = argb[r], d = argb[l + width], e = argb[m + width], f = argb[r + width];
            int rb = (a & 0xff00ff) + (c & 0xff00ff) + (d & 0xff00ff) + (f & 0xff00ff) + 2 * ((b & 0xff00ff) + (e & 0xff00ff));
            int green = (a >> 8 & 255) + (c >> 8 & 255) + (d >> 8 & 255) + (f >> 8 & 255) + 2 * ((b >> 8 & 255) + (e >> 8 & 255));
            int red = rb >>> 16, blue = rb & 0xffff;
            u[to + x / 2] = (byte) (-6596 * red - 22189 * green + 28785 * blue + (128 << 19) + (1 << 18) >> 19);
            v[to + x / 2] = (byte) (28784 * red - 26145 * green - 2639 * blue + (128 << 19) + (1 << 18) >> 19);
        }
    }
}
