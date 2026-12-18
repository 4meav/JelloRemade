package com.mentalfrostbyte.compat;

/**
 * 26.4 (CR-B5-MC) removed {@code Mth.clamp}. These are 26.3's bodies, so the result is the same as before, including
 * when min > max ({@link Math#clamp} throws there). The MC 26.4.1 codemod points {@code Mth.clamp} calls here.
 */
public final class MthCompat {
    private MthCompat() {
    }

    public static int clamp(int value, int min, int max) {
        return Math.min(Math.max(value, min), max);
    }

    public static long clamp(long value, long min, long max) {
        return Math.min(Math.max(value, min), max);
    }

    public static float clamp(float value, float min, float max) {
        return value < min ? min : Math.min(value, max);
    }

    public static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(value, max);
    }
}
