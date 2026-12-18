package com.mentalfrostbyte.jello.ai.plan;

/**
 * Block positions packed in a {@code long}, laid out like Minecraft's {@code BlockPos.asLong} (x 26 bits, z 26 bits,
 * y 12 bits), so the game side converts with {@code BlockPos.of} and {@code asLong} at no cost.
 */
public final class Pos {
    private static final long MASK_26 = (1L << 26) - 1;

    private Pos() {
    }

    public static long pack(int x, int y, int z) {
        return ((long) x & MASK_26) << 38 | ((long) z & MASK_26) << 12 | (long) y & 0xFFFL;
    }

    public static int x(long p) {
        return (int) (p >> 38);
    }

    public static int y(long p) {
        return (int) (p << 52 >> 52);
    }

    public static int z(long p) {
        return (int) (p << 26 >> 38);
    }

    public static long offset(long p, int dx, int dy, int dz) {
        return pack(x(p) + dx, y(p) + dy, z(p) + dz);
    }

    public static double dist(long a, long b) {
        double dx = x(a) - x(b);
        double dy = y(a) - y(b);
        double dz = z(a) - z(b);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public static double distXZ(long a, long b) {
        double dx = x(a) - x(b);
        double dz = z(a) - z(b);
        return Math.sqrt(dx * dx + dz * dz);
    }

    public static String str(long p) {
        return x(p) + " " + y(p) + " " + z(p);
    }
}
