package dev.gooseify.client.video;

/** The transform of AAC: 2n windowed samples in, n frequencies out. Done as a complex Fourier transform of n/2 points. */
final class Mdct {
    private final int n, half;
    private final double[] turnRe, turnIm, stepRe, stepIm, re, im, fold;

    Mdct(int n) {
        this.n = n;
        half = n / 2;
        turnRe = new double[half];
        turnIm = new double[half];
        stepRe = new double[half];
        stepIm = new double[half];
        re = new double[half];
        im = new double[half];
        fold = new double[n];
        for (int i = 0; i < half; i++) {
            turnRe[i] = Math.cos(-Math.PI * (8 * i + 1) / (8.0 * n));
            turnIm[i] = Math.sin(-Math.PI * (8 * i + 1) / (8.0 * n));
            stepRe[i] = Math.cos(-2 * Math.PI * i / half);
            stepIm[i] = Math.sin(-2 * Math.PI * i / half);
        }
    }

    /** With the factor of two that AAC has in it. */
    void run(double[] in, double[] out, int to) {
        // Folding the four quarters leaves a cosine transform (DCT-IV) of n points.
        for (int i = 0; i < half; i++) {
            fold[i] = -in[n + half - 1 - i] - in[n + half + i];
            fold[half + i] = in[i] - in[n - 1 - i];
        }
        for (int i = 0; i < half; i++) {
            double a = fold[2 * i], b = fold[n - 1 - 2 * i];
            int at = Integer.reverse(i) >>> 32 - Integer.numberOfTrailingZeros(half);
            re[at] = a * turnRe[i] - b * turnIm[i];
            im[at] = a * turnIm[i] + b * turnRe[i];
        }
        for (int size = 1; size < half; size *= 2)
            for (int from = 0; from < half; from += 2 * size)
                for (int i = 0; i < size; i++) {
                    int p = from + i, q = p + size, s = i * (half / size / 2);
                    double x = re[q] * stepRe[s] - im[q] * stepIm[s], y = re[q] * stepIm[s] + im[q] * stepRe[s];
                    re[q] = re[p] - x;
                    im[q] = im[p] - y;
                    re[p] += x;
                    im[p] += y;
                }
        for (int i = 0; i < half; i++) {
            out[to + 2 * i] = 2 * (re[i] * turnRe[i] - im[i] * turnIm[i]);
            out[to + n - 1 - 2 * i] = -2 * (re[i] * turnIm[i] + im[i] * turnRe[i]);
        }
    }
}
