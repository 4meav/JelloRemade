package com.mentalfrostbyte.jello.module.impl.render.culling;

/**
 * The occlusion test of {@link com.mentalfrostbyte.jello.module.impl.render.EntityCulling}, kept free of the game so
 * it can be tested on its own: walks the blocks a straight line passes through, one block at a time, and says whether
 * any of them is opaque.
 * <p>The block the line starts in (the camera's) and the block it ends in (the target point's) never count: a camera
 * inside a block, or a target corner just inside a wall, must not hide anything. Lines longer than {@link #MAX_STEPS}
 * blocks count as clear.
 */
public final class OcclusionRay {
    /** Whether the block at (x, y, z) hides what is behind it. */
    @FunctionalInterface
    public interface Opacity {
        boolean opaque(int x, int y, int z);
    }

    /** Longer lines are not walked: they count as clear (shown). */
    public static final int MAX_STEPS = 512;

    private OcclusionRay() {
    }

    /** True when the line from (sx, sy, sz) to (ex, ey, ez) passes through no opaque block between its two ends. */
    public static boolean clear(double sx, double sy, double sz, double ex, double ey, double ez, Opacity opacity) {
        int x = floor(sx);
        int y = floor(sy);
        int z = floor(sz);
        int endX = floor(ex);
        int endY = floor(ey);
        int endZ = floor(ez);
        double dx = ex - sx;
        double dy = ey - sy;
        double dz = ez - sz;
        int stepX = dx > 0 ? 1 : dx < 0 ? -1 : 0;
        int stepY = dy > 0 ? 1 : dy < 0 ? -1 : 0;
        int stepZ = dz > 0 ? 1 : dz < 0 ? -1 : 0;
        // How far along the line (0 at the start, 1 at the end) one block takes in each axis, and where the line
        // crosses into the next block in each axis.
        double deltaX = stepX == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dx);
        double deltaY = stepY == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dy);
        double deltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dz);
        double nextX = stepX == 0 ? Double.POSITIVE_INFINITY : (stepX > 0 ? x + 1 - sx : sx - x) * deltaX;
        double nextY = stepY == 0 ? Double.POSITIVE_INFINITY : (stepY > 0 ? y + 1 - sy : sy - y) * deltaY;
        double nextZ = stepZ == 0 ? Double.POSITIVE_INFINITY : (stepZ > 0 ? z + 1 - sz : sz - z) * deltaZ;

        for (int steps = 0; steps < MAX_STEPS; steps++) {
            if (nextX <= nextY && nextX <= nextZ) {
                if (nextX > 1.0) {
                    return true;
                }
                x += stepX;
                nextX += deltaX;
            } else if (nextY <= nextZ) {
                if (nextY > 1.0) {
                    return true;
                }
                y += stepY;
                nextY += deltaY;
            } else {
                if (nextZ > 1.0) {
                    return true;
                }
                z += stepZ;
                nextZ += deltaZ;
            }
            if (x == endX && y == endY && z == endZ) {
                return true;
            }
            if (opacity.opaque(x, y, z)) {
                return false;
            }
        }
        return true;
    }

    private static int floor(double value) {
        int i = (int) value;
        return value < i ? i - 1 : i;
    }
}
