package com.mentalfrostbyte.jello.music.bars;

import com.mentalfrostbyte.jello.util.system.math.MathHelper;
import com.mentalfrostbyte.jello.util.system.sound.FFT;

import java.util.Arrays;

/**
 * Turns the computer's sound into levels for the music bars: the last {@link #SIZE} stereo frames, mixed to one channel
 * and put through the FFT that Jello Music's own bars use, at the same scale. Those frames are all it ever keeps.
 */
final class SoundSpectrum {
    /** Jello Music's usual rate, so a bar stands for the same notes whichever of the two it follows. */
    static final int RATE = 44_100;
    /** One AAC frame, as Jello Music analyses them. */
    static final int SIZE = 1024;
    /** The levels of silence; shared, never written to. */
    static final double[] SILENCE = new double[SIZE / 2];

    private final float[] ring = new float[SIZE];
    private int next;

    /** Adds {@code frames} frames of 16-bit stereo. */
    void add(short[] stereo, int frames) {
        for (int i = Math.max(0, frames - SIZE); i < frames; i++) {
            // left + right: the scale Jello Music's decoder gives its FFT (twice a 16-bit sample)
            this.ring[this.next] = stereo[2 * i] + stereo[2 * i + 1];
            this.next = (this.next + 1) % SIZE;
        }
    }

    /** Forgets every sample. */
    void clear() {
        Arrays.fill(this.ring, 0.0F);
        this.next = 0;
    }

    // The FFT's working arrays, kept between steps (the listening thread is the only user): at a step every 15 ms,
    // new ones each time were about 2 MB of garbage a second.
    private final double[] re = new double[SIZE];
    private final double[] im = new double[SIZE];

    /**
     * The FFT magnitudes now, low notes first: the same numbers as {@link FFT#transform} and
     * {@link MathHelper#calculateAmplitudes} (the same operations in the same order), computed in place. The result is
     * a new array each time, since the game reads the last one while the next is made.
     */
    double[] levels() {
        boolean silent = true;
        int bits = Integer.numberOfTrailingZeros(SIZE);
        Arrays.fill(this.im, 0.0);
        for (int i = 0; i < SIZE; i++) {
            float sample = this.ring[(this.next + i) % SIZE];
            silent &= sample == 0.0F;
            this.re[Integer.reverse(i) >>> 32 - bits] = sample;
        }
        if (silent) {
            return SILENCE;
        }
        double[] re = this.re;
        double[] im = this.im;
        for (int size = 2; size <= SIZE; size <<= 1) {
            int half = size >> 1;
            double angle = -2.0 * Math.PI / size;
            double stepRe = Math.cos(angle);
            double stepIm = Math.sin(angle);
            for (int start = 0; start < SIZE; start += size) {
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
        double[] amplitudes = new double[SIZE / 2];
        for (int i = 0; i < amplitudes.length; i++) {
            float real = (float) re[i];
            float imaginary = (float) im[i];
            amplitudes[i] = Math.sqrt(real * real + imaginary * imaginary);
        }
        return amplitudes;
    }
}
