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

    /** The FFT magnitudes now, low notes first. */
    double[] levels() {
        float[] samples = new float[SIZE];
        boolean silent = true;
        for (int i = 0; i < SIZE; i++) {
            samples[i] = this.ring[(this.next + i) % SIZE];
            silent &= samples[i] == 0.0F;
        }
        if (silent) {
            return SILENCE;
        }
        float[][] spectrum = FFT.transform(samples);
        return MathHelper.calculateAmplitudes(spectrum[0], spectrum[1]);
    }
}
