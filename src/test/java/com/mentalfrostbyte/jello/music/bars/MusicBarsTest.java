package com.mentalfrostbyte.jello.music.bars;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** From samples to bars, which sound the bars follow, and how they fade. */
class MusicBarsTest {
    /** {@code frames} frames of a sine, left and right at their own level (0 to 1). */
    static short[] tone(double hz, double left, double right, int frames) {
        short[] stereo = new short[frames * 2];
        for (int i = 0; i < frames; i++) {
            double s = Math.sin(2 * Math.PI * hz * i / SoundSpectrum.RATE) * 32767;
            stereo[2 * i] = (short) (s * left);
            stereo[2 * i + 1] = (short) (s * right);
        }
        return stereo;
    }

    private static int loudest(double[] levels) {
        int best = 0;
        for (int i = 1; i < levels.length; i++) {
            best = levels[i] > levels[best] ? i : best;
        }
        return best;
    }

    @Test
    void aToneStandsAtItsOwnBar() {
        for (int bar : new int[]{3, 20, 100}) {
            double hz = bar * (double) SoundSpectrum.RATE / SoundSpectrum.SIZE;
            SoundSpectrum s = new SoundSpectrum();
            s.add(tone(hz, 0.5, 0.5, 2048), 2048);
            double[] levels = s.levels();
            assertEquals(SoundSpectrum.SIZE / 2, levels.length);
            assertEquals(bar, loudest(levels));
            assertTrue(MusicBars.height(levels[bar], 1.0F) > 200, "half volume stands tall: " + MusicBars.height(levels[bar], 1.0F));
            assertTrue(MusicBars.height(levels[bar + 8], 1.0F) <= 0, "and the bars beside it don't");
        }
    }

    @Test
    void theScaleIsJelloMusics() {
        // a tone of amplitude A (16-bit, both sides) gives 2A * SIZE / 2, as the MusicManager's frames do
        SoundSpectrum s = new SoundSpectrum();
        s.add(tone(10 * (double) SoundSpectrum.RATE / SoundSpectrum.SIZE, 0.25, 0.25, SoundSpectrum.SIZE), SoundSpectrum.SIZE);
        double expected = 2 * 0.25 * 32767 * SoundSpectrum.SIZE / 2;
        assertEquals(expected, s.levels()[10], expected * 0.01);
    }

    @Test
    void oneSideIsEnoughAndPacketsJoinUp() {
        double hz = 20 * (double) SoundSpectrum.RATE / SoundSpectrum.SIZE;
        short[] all = tone(hz, 0.5, 0, 4410);
        SoundSpectrum s = new SoundSpectrum();
        for (int at = 0; at < 4410; at += 441) { // Windows' 10 ms packets
            s.add(Arrays.copyOfRange(all, at * 2, (at + 441) * 2), 441);
        }
        double[] levels = s.levels();
        assertEquals(20, loudest(levels));
        assertTrue(MusicBars.height(levels[20], 1.0F) > 150);
        assertTrue(MusicBars.height(levels[30], 1.0F) <= 0, "no break between packets");
    }

    @Test
    void silenceHasNoBars() {
        SoundSpectrum s = new SoundSpectrum();
        assertSame(SoundSpectrum.SILENCE, s.levels());
        short[] noise = new short[2048];
        Random random = new Random(7);
        for (int i = 0; i < noise.length; i++) {
            noise[i] = (short) (random.nextInt(5) - 2); // what Windows' mixer leaves while nothing plays
        }
        s.add(noise, 1024);
        List<Double> bars = new ArrayList<>();
        MusicBars.follow(bars, s.levels(), 1);
        assertFalse(MusicBars.anyShown(bars));
        s.add(tone(440, 1, 1, 1024), 1024);
        s.clear();
        assertSame(SoundSpectrum.SILENCE, s.levels(), "clear() keeps nothing");
    }

    @Test
    void jelloMusicGoesFirst() {
        assertEquals(MusicBars.Source.JELLO_MUSIC, MusicBars.source(true, true, true));
        assertEquals(MusicBars.Source.JELLO_MUSIC, MusicBars.source(true, true, false));
        assertEquals(MusicBars.Source.COMPUTER, MusicBars.source(false, true, true));
        assertEquals(MusicBars.Source.NONE, MusicBars.source(false, true, false), "off by default");
        assertEquals(MusicBars.Source.NONE, MusicBars.source(false, false, true), "bars hidden: nothing to listen for");
    }

    @Test
    void barsFadeOutOnSilence() {
        SoundSpectrum s = new SoundSpectrum();
        s.add(tone(20 * (double) SoundSpectrum.RATE / SoundSpectrum.SIZE, 1, 1, 1024), 1024);
        List<Double> bars = new ArrayList<>();
        MusicBars.follow(bars, s.levels(), 1);
        assertTrue(MusicBars.anyShown(bars));
        float before = MusicBars.height(bars.get(20), 1.0F);
        int frames = 0;
        while (MusicBars.anyShown(bars)) {
            MusicBars.follow(bars, SoundSpectrum.SILENCE, 1);
            float now = MusicBars.height(bars.get(20), 1.0F);
            assertTrue(now < before, "only ever down");
            before = now;
            assertTrue(++frames < 60, "gone within a second");
        }
        assertTrue(frames > 10, "a fade, not a cut: " + frames + " frames");
    }

    @Test
    void theFadeTakesTheSameTimeAtAnyFrameRate() {
        List<Double> at60 = new ArrayList<>(List.of(1.0E7));
        List<Double> at240 = new ArrayList<>(List.of(1.0E7));
        for (int i = 0; i < 12; i++) {
            MusicBars.follow(at60, new double[1], 1);
        }
        for (int i = 0; i < 48; i++) {
            MusicBars.follow(at240, new double[1], 0.25F);
        }
        assertEquals(MusicBars.height(at60.get(0), 1), MusicBars.height(at240.get(0), 1), 10.0F);
    }
}
