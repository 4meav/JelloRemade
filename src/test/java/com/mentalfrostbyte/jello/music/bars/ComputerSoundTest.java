package com.mentalfrostbyte.jello.music.bars;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When the listener runs, and what it does when the output device goes away. A stand-in plays the sound. */
class ComputerSoundTest {
    private final AtomicInteger opened = new AtomicInteger();
    private final AtomicInteger closed = new AtomicInteger();
    private volatile boolean playing = true;
    private volatile boolean unplugged;
    private volatile Thread reader;
    private ComputerSound sound;

    private final class Device implements SoundInput {
        private final short[] tone = MusicBarsTest.tone(440, 0.5, 0.5, 661);
        private boolean waiting;

        @Override
        public int read(short[] buffer) throws IOException {
            ComputerSoundTest.this.reader = Thread.currentThread();
            if (ComputerSoundTest.this.unplugged) {
                throw new IOException("device unplugged");
            }
            this.waiting = !this.waiting; // one packet a round
            if (!this.waiting || !ComputerSoundTest.this.playing) {
                this.waiting = false;
                return 0;
            }
            System.arraycopy(this.tone, 0, buffer, 0, this.tone.length);
            return this.tone.length / 2;
        }

        @Override
        public void close() {
            ComputerSoundTest.this.closed.incrementAndGet();
        }
    }

    private SoundInput open() throws IOException {
        this.opened.incrementAndGet();
        if (this.unplugged) {
            throw new IOException("no output device");
        }
        return new Device();
    }

    @AfterEach
    void stop() {
        if (this.sound != null) {
            this.sound.shutdown();
        }
    }

    private static void until(BooleanSupplier what) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!what.getAsBoolean()) {
            assertTrue(System.nanoTime() < end, "timed out");
            Thread.sleep(2);
        }
    }

    @Test
    void nothingListensUntilItIsOn() throws Exception {
        this.sound = new ComputerSound(this::open, System::nanoTime);
        assertFalse(this.sound.isOn(), "off by default");
        assertSame(SoundSpectrum.SILENCE, this.sound.levels());
        assertFalse(this.sound.listening());
        this.sound.setOn(true);
        Thread.sleep(30);
        assertEquals(0, this.opened.get(), "on, but no bars ask yet");

        until(() -> this.sound.levels() != SoundSpectrum.SILENCE);
        assertEquals(1, this.opened.get());
        assertNotEquals(Thread.currentThread(), this.reader, "never the render thread");
        this.sound.setOn(false);
        until(() -> !this.sound.listening());
        assertEquals(1, this.closed.get());
        assertSame(SoundSpectrum.SILENCE, this.sound.levels(), "nothing kept");
    }

    @Test
    void stopsWhenTheBarsStopAskingAndStartsAgain() throws Exception {
        AtomicLong clock = new AtomicLong(1);
        this.sound = new ComputerSound(this::open, clock::get);
        this.sound.setOn(true);
        until(() -> this.sound.levels() != SoundSpectrum.SILENCE);
        clock.addAndGet(TimeUnit.MILLISECONDS.toNanos(900));
        Thread.sleep(60);
        assertTrue(this.sound.listening(), "a slow frame is no reason to stop");
        clock.addAndGet(TimeUnit.MILLISECONDS.toNanos(200));
        until(() -> !this.sound.listening());
        assertEquals(1, this.closed.get());
        until(() -> this.sound.levels() != SoundSpectrum.SILENCE);
        assertEquals(2, this.opened.get());
    }

    @Test
    void stopsWhileTheWindowIsMinimizedAndStartsAgainAfter() throws Exception {
        AtomicLong clock = new AtomicLong(1);
        AtomicBoolean minimized = new AtomicBoolean();
        this.sound = new ComputerSound(this::open, clock::get, minimized::get);
        this.sound.setOn(true);
        until(() -> this.sound.levels() != SoundSpectrum.SILENCE);
        minimized.set(true);
        this.sound.levels();
        clock.addAndGet(TimeUnit.MILLISECONDS.toNanos(1100));
        until(() -> !this.sound.listening());
        assertEquals(1, this.closed.get());
        this.sound.levels();
        Thread.sleep(60);
        assertFalse(this.sound.listening(), "frames drawn while minimized don't start it");
        minimized.set(false);
        until(() -> this.sound.levels() != SoundSpectrum.SILENCE);
        assertEquals(2, this.opened.get());
    }

    @Test
    void silenceAfterTheSoundStops() {
        AtomicLong clock = new AtomicLong(TimeUnit.SECONDS.toNanos(10));
        this.sound = new ComputerSound(this::open, clock::get);
        this.sound.setOn(true);
        this.sound.step();
        this.playing = false;
        clock.addAndGet(TimeUnit.MILLISECONDS.toNanos(30));
        this.sound.step();
        assertNotSame(SoundSpectrum.SILENCE, this.sound.latest(), "a short gap between packets is no silence");
        clock.addAndGet(TimeUnit.MILLISECONDS.toNanos(60));
        this.sound.step();
        assertSame(SoundSpectrum.SILENCE, this.sound.latest());
        assertEquals(1, this.opened.get(), "silence doesn't reopen anything");
    }

    @Test
    void comesBackAfterTheDeviceWasUnplugged() {
        AtomicLong clock = new AtomicLong(TimeUnit.SECONDS.toNanos(10));
        this.sound = new ComputerSound(this::open, clock::get);
        this.sound.setOn(true);
        this.sound.step();
        assertNotSame(SoundSpectrum.SILENCE, this.sound.latest());

        this.unplugged = true;
        this.sound.step();
        assertSame(SoundSpectrum.SILENCE, this.sound.latest());
        assertEquals(1, this.closed.get());
        this.sound.step();
        assertEquals(1, this.opened.get(), "waits a moment before it opens again");
        clock.addAndGet(TimeUnit.MILLISECONDS.toNanos(250));
        this.sound.step();
        assertEquals(2, this.opened.get(), "no device yet");
        clock.addAndGet(TimeUnit.SECONDS.toNanos(1));
        this.sound.step();
        assertEquals(2, this.opened.get(), "no hammering while there is none");

        this.unplugged = false;
        clock.addAndGet(TimeUnit.SECONDS.toNanos(2));
        this.sound.step();
        assertEquals(3, this.opened.get());
        assertNotSame(SoundSpectrum.SILENCE, this.sound.latest());
    }

    @Test
    void shutdownStopsTheThreadForGood() throws Exception {
        this.sound = new ComputerSound(this::open, System::nanoTime);
        this.sound.setOn(true);
        until(() -> this.sound.levels() != SoundSpectrum.SILENCE);
        this.sound.shutdown();
        assertFalse(this.sound.listening());
        assertEquals(1, this.closed.get());
        this.sound.levels();
        assertFalse(this.sound.listening());
    }

    @Test
    void withoutSupportItNeverRuns() {
        this.sound = new ComputerSound(null, System::nanoTime);
        this.sound.setOn(true);
        assertFalse(this.sound.supported());
        assertFalse(this.sound.active());
        assertTrue(this.sound.isOn(), "the saved choice is kept");
        assertSame(SoundSpectrum.SILENCE, this.sound.levels());
        assertFalse(this.sound.listening());
        assertFalse(this.sound.leavesOutMinecraft());
    }
}
