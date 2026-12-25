package dev.gooseify.client.video;

/**
 * How much noise can hide in each band of a spectrum. After J. D. Johnston's model (1988): each band masks those around it, tones less than noise,
 * and what's too quiet to hear needn't be kept at all.
 */
final class Hearing {
    /** How much further below the masking sound than the model says noise is kept, in dB, as this is only a simple one. */
    private static final double SPARE = 3;
    /** How fast masking falls off, in dB for each Bark: towards lower bands and towards higher ones. */
    private static final double BELOW = 27, ABOVE = 12;

    private final int n;
    private final int[] bands;
    private final double[] quiet, bark, spread, energy, tone, power;

    /** For spectra of n frequencies up to half the rate. */
    Hearing(int n, int[] bands, int rate) {
        this.n = n;
        this.bands = bands;
        int count = bands.length - 1;
        quiet = new double[count];
        bark = new double[count];
        spread = new double[count * count];
        energy = new double[count];
        tone = new double[count];
        power = new double[n + 1];
        for (int b = 0; b < count; b++) {
            double least = Double.MAX_VALUE, hertz = rate / 2.0 / n;
            for (int k = bands[b]; k < bands[b + 1]; k++) least = Math.min(least, threshold((k + 0.5) * hertz / 1000));
            // The loudest sine there can be is taken for 96 dB; a sound's power comes out 2 n^2 times as large in the spectrum.
            quiet[b] = Math.pow(10, (least - 96) / 10) * (32767.0 * 32767 / 2) * 2 * n * n;
            double f = (bands[b] + bands[b + 1]) / 2.0 * hertz / 1000;
            bark[b] = 13 * Math.atan(0.76 * f) + 3.5 * Math.atan(f * f / 56.25);
        }
        for (int b = 0; b < count; b++) {
            double all = 0;
            for (int a = 0; a < count; a++) {
                double d = bark[b] - bark[a];
                spread[b * count + a] = Math.pow(10, (d < 0 ? d * BELOW : -d * ABOVE) / 10);
                all += spread[b * count + a] * (bands[a + 1] - bands[a]) / (bands[b + 1] - bands[b]);
            }
            // So that an even spectrum stays as it is, however many bands there are close by.
            for (int a = 0; a < count; a++) spread[b * count + a] /= all;
        }
    }

    /** The quietest tone that can be heard, in dB, at so many kHz (E. Terhardt, 1979), but no more than 45, as young ears do better up high. */
    private static double threshold(double f) {
        return Math.min(45, 3.64 * Math.pow(f, -0.8) - 6.5 * Math.exp(-0.6 * (f - 3.3) * (f - 3.3)) + 0.001 * f * f * f * f);
    }

    /** Works out the energy of the noise each band may have, for the spectrum at {@code at}. */
    void mask(double[] x, int at, double[] to, int tt) {
        int count = bands.length - 1;
        // Cosines alone miss some of a tone, depending on its phase; the neighbours tell about the sines.
        for (int k = 0; k < n; k++) {
            double side = (k + 1 < n ? x[at + k + 1] : 0) - (k > 0 ? x[at + k - 1] : 0);
            power[k] = x[at + k] * x[at + k] + side * side + 1e-3;
        }
        for (int b = 0; b < count; b++) {
            double sum = 0;
            for (int k = bands[b]; k < bands[b + 1]; k++) sum += x[at + k] * x[at + k];
            energy[b] = sum;
            tone[b] = tonal(b);
        }
        for (int b = 0; b < count; b++) {
            double sum = 0, tonal = 0;
            for (int a = 0; a < count; a++) {
                double part = energy[a] * spread[b * count + a];
                sum += part;
                tonal += part * tone[a];
            }
            double how = sum > 0 ? tonal / sum : 0, below = SPARE + how * (14.5 + bark[b]) + (1 - how) * 5.5;
            to[tt + b] = Math.max(sum * Math.pow(10, -below / 10), quiet[b]);
        }
    }

    /** From 0 for noise to 1 for a tone, by how uneven the powers around are: their geometric mean against the plain one. */
    private double tonal(int b) {
        int middle = (bands[b] + bands[b + 1]) / 2, reach = Math.max(8, (bands[b + 1] - bands[b]) / 2);
        int from = Math.max(0, middle - reach), to = Math.min(n, middle + reach);
        double sum = 0, logs = 0;
        for (int k = from; k < to; k++) {
            sum += power[k];
            logs += Math.log(power[k]);
        }
        int c = to - from;
        double flat = 10 / Math.log(10) * (logs / c - Math.log(sum / c));
        return Math.clamp((-flat - 3) / 12, 0, 1);
    }
}
