package com.mentalfrostbyte.jello.music.bars;

import com.sun.jna.Platform;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * "Computer sound" (Jello Settings › Music): lets the music bars follow whatever the computer is playing, in any
 * program. It listens to the sound Windows sends to the speakers and knows nothing about what plays it: no player's
 * connection, song or state switches it on, times it or shapes it.
 *
 * <p>Off by default. While it is on, it listens only as long as the bars ask for levels each frame
 * ({@link #levels()}), on a thread of its own. Samples stay in memory for one FFT ({@link SoundSpectrum}); they are never
 * saved, logged or sent.
 */
public final class ComputerSound {
    private static final Logger LOGGER = LogManager.getLogger("Jello computer sound");
    private static volatile ComputerSound instance = new ComputerSound(Platform.isWindows() ? WinSoundInput::open : null, System::nanoTime, ComputerSound::windowMinimized);

    private static final long STEP_MS = 15;
    /** The bars stopped asking (hidden, a menu, another mode): listening ends this much later. */
    private static final long IDLE_NANOS = TimeUnit.SECONDS.toNanos(1);
    /** Windows sends no packets while nothing plays: after this long without one it is silent. */
    private static final long GAP_NANOS = TimeUnit.MILLISECONDS.toNanos(60);
    /** Waits before opening again: after the device went away, and after opening failed. */
    private static final long REOPEN_NANOS = TimeUnit.MILLISECONDS.toNanos(250);
    private static final long RETRY_NANOS = TimeUnit.SECONDS.toNanos(3);

    private final SoundInput.@Nullable Opener opener;
    private final LongSupplier clock;
    private final BooleanSupplier minimized;

    private volatile boolean on;
    private volatile boolean stopped;
    private volatile long askedAt;
    private volatile double[] latest = SoundSpectrum.SILENCE;
    private volatile @Nullable Thread thread;

    // The listening thread's own.
    private final SoundSpectrum spectrum = new SoundSpectrum();
    private final short[] packet = new short[2 * 4096];
    private @Nullable SoundInput input;
    private long openAt;
    private long heardAt;
    private boolean announced;
    private @Nullable String lastProblem;

    ComputerSound(SoundInput.@Nullable Opener opener, LongSupplier clock) {
        this(opener, clock, () -> false);
    }

    ComputerSound(SoundInput.@Nullable Opener opener, LongSupplier clock, BooleanSupplier minimized) {
        this.opener = opener;
        this.clock = clock;
        this.minimized = minimized;
    }

    private static boolean windowMinimized() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.getWindow() != null && mc.getWindow().isIconified();
    }

    public static ComputerSound get() {
        return instance;
    }

    /** Captures only. */
    static void install(ComputerSound sound) {
        instance = sound;
    }

    /** False where Jello can't listen to the computer's sound (anything but Windows for now). */
    public boolean supported() {
        return this.opener != null;
    }

    /** True when Minecraft's own sound is left out, false when this Windows can only give all of it. */
    public boolean leavesOutMinecraft() {
        return this.supported() && WinSoundInput.leavesOutOwnSound();
    }

    /** The setting as saved, also where it isn't {@link #supported()}. */
    public boolean isOn() {
        return this.on;
    }

    public void setOn(boolean on) {
        this.on = on;
    }

    /** True when the bars may use it. */
    public boolean active() {
        return this.on && this.supported();
    }

    /**
     * The newest levels, for the bars to follow. Call once per frame while they may show: that is what keeps it listening.
     * While the window is minimized nobody sees the bars, so asking doesn't keep it listening: it stops after
     * {@link #IDLE_NANOS} and starts again on the first frame after the window comes back.
     */
    public double[] levels() {
        if (this.minimized.getAsBoolean()) {
            return this.latest;
        }
        this.askedAt = this.clock.getAsLong();
        if (this.thread == null) {
            this.start();
        }
        return this.latest;
    }

    private synchronized void start() {
        if (this.thread == null && !this.stopped && this.active()) {
            Thread listener = new Thread(this::listen, "Jello computer sound");
            listener.setDaemon(true);
            this.thread = listener;
            listener.start();
        }
    }

    /** The game closes: stops listening for good. */
    public void shutdown() {
        Thread listener;
        synchronized (this) {
            this.stopped = true;
            listener = this.thread;
        }
        if (listener != null) {
            listener.interrupt();
            try {
                listener.join(1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** The newest levels, without asking for more. */
    double[] latest() {
        return this.latest;
    }

    boolean listening() {
        return this.thread != null;
    }

    // ---- the listening thread ----

    private void listen() {
        this.openAt = this.clock.getAsLong();
        try {
            while (this.active() && !this.stopped && this.clock.getAsLong() - this.askedAt < IDLE_NANOS) {
                this.step();
                Thread.sleep(STEP_MS);
            }
        } catch (InterruptedException e) {
            // shutdown()
        } finally {
            this.close();
            synchronized (this) {
                this.thread = null;
            }
        }
    }

    /** One round: opens the sound when it isn't open, takes in what arrived and works out the levels. */
    void step() {
        long now = this.clock.getAsLong();
        if (this.input == null && now - this.openAt >= 0) {
            this.open(now);
        }

        boolean heard = false;
        try {
            int frames;
            while (this.input != null && (frames = this.input.read(this.packet)) > 0) {
                this.spectrum.add(this.packet, frames);
                heard = true;
            }
        } catch (IOException | RuntimeException e) {
            this.problem(e);
            this.close();
            this.openAt = now + REOPEN_NANOS;
        }

        if (heard) {
            this.heardAt = now;
            this.lastProblem = null;
            this.latest = this.spectrum.levels();
        } else if (now - this.heardAt > GAP_NANOS) {
            this.spectrum.clear();
            this.latest = SoundSpectrum.SILENCE;
        }
    }

    private void open(long now) {
        try {
            this.input = this.opener.open();
            if (!this.announced) {
                this.announced = true;
                LOGGER.info("Listening to the computer's sound{}", this.leavesOutMinecraft() ? ", without Minecraft's own" : "");
            }
        } catch (IOException | RuntimeException | LinkageError e) {
            this.problem(e);
            this.openAt = now + RETRY_NANOS;
        }
    }

    /** Stops listening and forgets what was heard. */
    private void close() {
        SoundInput open = this.input;
        this.input = null;
        if (open != null) {
            open.close();
        }
        this.spectrum.clear();
        Arrays.fill(this.packet, (short) 0);
        this.latest = SoundSpectrum.SILENCE;
    }

    /** Logs a problem once until sound comes in again, not at every retry. */
    private void problem(Throwable e) {
        String what = String.valueOf(e.getMessage());
        if (!what.equals(this.lastProblem)) {
            this.lastProblem = what;
            LOGGER.warn("Can't listen to the computer's sound: {}", what);
        }
    }
}
