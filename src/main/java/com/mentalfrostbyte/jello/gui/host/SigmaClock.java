package com.mentalfrostbyte.jello.gui.host;

import java.util.Date;
import java.util.function.LongSupplier;

/**
 * The single time source for Sigma's GUI and HUD (doc 04 section 6.7).
 *
 * <p>Ported code that used {@code new Date()} or {@code System.currentTimeMillis()} for animation
 * calls {@link #date()} or {@link #millis()} instead. In normal play this is the wall clock; capture
 * mode (lane V) installs a fixed or stepped source with {@link #setSource} so screenshots are
 * deterministic.
 */
public final class SigmaClock {
    private static final LongSupplier WALL_CLOCK = System::currentTimeMillis;
    private static volatile LongSupplier source = WALL_CLOCK;

    private SigmaClock() {
    }

    /** Current time in milliseconds, like {@code System.currentTimeMillis()}. */
    public static long millis() {
        return source.getAsLong();
    }

    /** Current time as a {@link Date}, like {@code new Date()}. */
    public static Date date() {
        return new Date(millis());
    }

    /** Replaces the time source (capture mode). */
    public static void setSource(LongSupplier newSource) {
        source = newSource == null ? WALL_CLOCK : newSource;
    }

    /** Restores the wall clock. */
    public static void resetSource() {
        source = WALL_CLOCK;
    }

    public static boolean isWallClock() {
        return source == WALL_CLOCK;
    }
}
