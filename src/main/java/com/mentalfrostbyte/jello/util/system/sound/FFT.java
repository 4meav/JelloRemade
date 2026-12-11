package com.mentalfrostbyte.jello.util.system.sound;

/**
 * Forward discrete Fourier transform for the music visualizer (radix-2, unnormalized). Replaces upstream's
 * {@code util.client.music.JavaFFT} (taken from the jipes library), which the port does not carry; the magnitudes are
 * the same, so {@code MathHelper.calculateAmplitudes} gives the old visualizer values.
 */
public final class FFT {
    private FFT() {
    }

    /**
     * Transforms real samples. The length must be a power of two.
     *
     * @return {@code {real, imaginary}}, each as long as the input
     */
    public static float[][] transform(float[] samples) {
        int n = samples.length;
        if (n == 0 || (n & n - 1) != 0) {
            throw new IllegalArgumentException("FFT length must be a power of two, was " + n);
        }

        double[] re = new double[n];
        double[] im = new double[n];
        int bits = Integer.numberOfTrailingZeros(n);
        for (int i = 0; i < n; i++) {
            int j = bits == 0 ? 0 : Integer.reverse(i) >>> 32 - bits;
            re[j] = samples[i];
        }

        for (int size = 2; size <= n; size <<= 1) {
            int half = size >> 1;
            double angle = -2.0 * Math.PI / size;
            double stepRe = Math.cos(angle);
            double stepIm = Math.sin(angle);
            for (int start = 0; start < n; start += size) {
                double wRe = 1.0;
                double wIm = 0.0;
                for (int k = 0; k < half; k++) {
                    int a = start + k;
                    int b = a + half;
                    double tRe = wRe * re[b] - wIm * im[b];
                    double tIm = wRe * im[b] + wIm * re[b];
                    re[b] = re[a] - tRe;
                    im[b] = im[a] - tIm;
                    re[a] += tRe;
                    im[a] += tIm;
                    double nextRe = wRe * stepRe - wIm * stepIm;
                    wIm = wRe * stepIm + wIm * stepRe;
                    wRe = nextRe;
                }
            }
        }

        float[] real = new float[n];
        float[] imaginary = new float[n];
        for (int i = 0; i < n; i++) {
            real[i] = (float) re[i];
            imaginary[i] = (float) im[i];
        }

        return new float[][]{real, imaginary};
    }
}
