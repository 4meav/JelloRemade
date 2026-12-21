package com.mentalfrostbyte.jello.music.bars;

import com.mentalfrostbyte.jello.util.system.math.MathHelper;
import com.mentalfrostbyte.jello.util.system.sound.FFT;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

/** The levels computed in place are exactly the shared FFT's, so the bars move as before. */
class SoundSpectrumTest {
    /** What {@link SoundSpectrum#levels} did before: the shared FFT on a copy of the ring. */
    private static double[] reference(float[] ring, int next) {
        float[] samples = new float[SoundSpectrum.SIZE];
        for (int i = 0; i < SoundSpectrum.SIZE; i++) {
            samples[i] = ring[(next + i) % SoundSpectrum.SIZE];
        }
        float[][] spectrum = FFT.transform(samples);
        return MathHelper.calculateAmplitudes(spectrum[0], spectrum[1]);
    }

    @Test
    void sameLevelsAsTheSharedFft() {
        SoundSpectrum spectrum = new SoundSpectrum();
        float[] ring = new float[SoundSpectrum.SIZE];
        int next = 0;
        Random random = new Random(3);
        for (int round = 0; round < 40; round++) {
            int frames = 1 + random.nextInt(round % 3 == 0 ? 2000 : 300);
            short[] stereo = new short[frames * 2];
            for (int i = 0; i < stereo.length; i++) {
                stereo[i] = (short) (round % 5 == 0 ? random.nextInt(9) - 4 : random.nextInt(65536) - 32768);
            }
            spectrum.add(stereo, frames);
            for (int i = Math.max(0, frames - SoundSpectrum.SIZE); i < frames; i++) {
                ring[next] = stereo[2 * i] + stereo[2 * i + 1];
                next = (next + 1) % SoundSpectrum.SIZE;
            }
            double[] levels = spectrum.levels();
            assertArrayEquals(reference(ring, next), levels, 0.0, "round " + round);
            assertNotSame(levels, spectrum.levels(), "a new array each time: the game may still be reading the last one");
        }
        spectrum.clear();
        assertSame(SoundSpectrum.SILENCE, spectrum.levels());
    }
}
