package com.mentalfrostbyte.jello.util.system.sound;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FFTTest {
    @Test
    void matchesNaiveDft() {
        Random random = new Random(42);
        for (int n : new int[]{1, 2, 8, 64, 1024}) {
            float[] samples = new float[n];
            for (int i = 0; i < n; i++) {
                samples[i] = random.nextFloat() * 2.0F - 1.0F;
            }

            float[][] result = FFT.transform(samples);
            for (int k = 0; k < n; k++) {
                double re = 0.0;
                double im = 0.0;
                for (int t = 0; t < n; t++) {
                    double angle = -2.0 * Math.PI * k * t / n;
                    re += samples[t] * Math.cos(angle);
                    im += samples[t] * Math.sin(angle);
                }

                assertEquals(re, result[0][k], 1e-3, "re n=" + n + " k=" + k);
                assertEquals(im, result[1][k], 1e-3, "im n=" + n + " k=" + k);
            }
        }
    }

    @Test
    void sinePeaksAtItsBin() {
        int n = 512;
        float[] samples = new float[n];
        for (int i = 0; i < n; i++) {
            samples[i] = (float) Math.sin(2.0 * Math.PI * 20 * i / n);
        }

        float[][] result = FFT.transform(samples);
        int peak = 0;
        for (int k = 1; k < n / 2; k++) {
            if (Math.hypot(result[0][k], result[1][k]) > Math.hypot(result[0][peak], result[1][peak])) {
                peak = k;
            }
        }

        assertEquals(20, peak);
        assertEquals(n / 2.0, Math.hypot(result[0][20], result[1][20]), 1e-2);
    }

    @Test
    void rejectsLengthsThatAreNotPowersOfTwo() {
        assertThrows(IllegalArgumentException.class, () -> FFT.transform(new float[0]));
        assertThrows(IllegalArgumentException.class, () -> FFT.transform(new float[100]));
    }
}
