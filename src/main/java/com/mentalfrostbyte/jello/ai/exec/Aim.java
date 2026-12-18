package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.world.Nav;

/**
 * Look angles and which face of a block can really be hit from the eye (plan 3.5: reach 4.5, only what the crosshair
 * ray hits). Faces use Minecraft's 3D data values: 0 down, 1 up, 2 north (-Z), 3 south (+Z), 4 west (-X), 5 east (+X);
 * the opposite face is {@code face ^ 1}.
 */
public final class Aim {
    /** Vanilla survival block reach. */
    public static final double REACH = 4.5;

    static final int[] DX = {0, 0, 0, 0, -1, 1};
    static final int[] DY = {-1, 1, 0, 0, 0, 0};
    static final int[] DZ = {0, 0, -1, 1, 0, 0};

    private static final double INSIDE = 0.02;

    private Aim() {
    }

    /** Minecraft yaw toward a horizontal offset. */
    public static float yaw(double dx, double dz) {
        return (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
    }

    /** Minecraft pitch toward an offset (down is positive). */
    public static float pitch(double dx, double dy, double dz) {
        return (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
    }

    /** Degrees wrapped to [-180, 180). */
    public static float wrap(float degrees) {
        float d = degrees % 360f;
        if (d >= 180f) {
            d -= 360f;
        } else if (d < -180f) {
            d += 360f;
        }
        return d;
    }

    /** Largest of the yaw and pitch differences, in degrees. */
    public static float off(float yaw, float pitch, float targetYaw, float targetPitch) {
        return Math.max(Math.abs(wrap(targetYaw - yaw)), Math.abs(targetPitch - pitch));
    }

    public static double faceX(int x, int face) {
        return x + 0.5 + DX[face] * 0.5;
    }

    public static double faceY(int y, int face) {
        return y + 0.5 + DY[face] * 0.5;
    }

    public static double faceZ(int z, int face) {
        return z + 0.5 + DZ[face] * 0.5;
    }

    /** The eye is on the outer side of {@code face} of block (x, y, z). */
    static boolean facing(double ex, double ey, double ez, int x, int y, int z, int face) {
        return switch (face) {
            case 0 -> ey < y;
            case 1 -> ey > y + 1;
            case 2 -> ez < z;
            case 3 -> ez > z + 1;
            case 4 -> ex < x;
            default -> ex > x + 1;
        };
    }

    /**
     * The face of block (x, y, z) to hit for breaking or using it: the eye is outside it, its centre is within
     * {@code reach}, and the ray there passes only open blocks. The nearest such face, or -1.
     */
    public static int hitFace(Probe probe, double ex, double ey, double ez, int x, int y, int z, double reach) {
        int best = -1;
        double bestDistance = Double.MAX_VALUE;
        for (int face = 0; face < 6; face++) {
            if (!facing(ex, ey, ez, x, y, z, face)) {
                continue;
            }
            double px = faceX(x, face);
            double py = faceY(y, face);
            double pz = faceZ(z, face);
            double d = distance(ex, ey, ez, px, py, pz);
            if (d > reach || d >= bestDistance) {
                continue;
            }
            if (clear(probe, ex, ey, ez, px - DX[face] * INSIDE, py - DY[face] * INSIDE, pz - DZ[face] * INSIDE, x, y, z)) {
                best = face;
                bestDistance = d;
            }
        }
        return best;
    }

    /**
     * Where to click to fill block (x, y, z): the side {@code d} (a face index from the cell's point of view) whose
     * neighbour is a solid block that is safe to click (no doors, chests or other block entities), with its face
     * toward the cell in reach and in sight. The nearest, or -1. Click neighbour {@code cell + d} on face {@code d ^ 1}.
     */
    public static int placeSide(Probe probe, double ex, double ey, double ez, int x, int y, int z, double reach) {
        int best = -1;
        double bestDistance = Double.MAX_VALUE;
        for (int d = 0; d < 6; d++) {
            int nx = x + DX[d];
            int ny = y + DY[d];
            int nz = z + DZ[d];
            int e = probe.entry(nx, ny, nz);
            if (!Nav.placeAgainst(e) || Nav.has(e, Nav.F_NEVER_BREAK) || Nav.has(e, Nav.F_OPENABLE)) {
                continue;
            }
            int face = d ^ 1;
            if (!facing(ex, ey, ez, nx, ny, nz, face)) {
                continue;
            }
            double px = faceX(nx, face);
            double py = faceY(ny, face);
            double pz = faceZ(nz, face);
            double dist = distance(ex, ey, ez, px, py, pz);
            if (dist > reach || dist >= bestDistance) {
                continue;
            }
            if (clear(probe, ex, ey, ez, px - DX[face] * INSIDE, py - DY[face] * INSIDE, pz - DZ[face] * INSIDE, nx, ny, nz)) {
                best = d;
                bestDistance = dist;
            }
        }
        return best;
    }

    static double distance(double ax, double ay, double az, double bx, double by, double bz) {
        double dx = bx - ax;
        double dy = by - ay;
        double dz = bz - az;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * True when the segment from the eye to (tx, ty, tz), a point inside block (gx, gy, gz), passes only open blocks
     * before it gets there (the eye's own block is not checked).
     */
    static boolean clear(Probe probe, double ex, double ey, double ez, double tx, double ty, double tz,
                         int gx, int gy, int gz) {
        int x = (int) Math.floor(ex);
        int y = (int) Math.floor(ey);
        int z = (int) Math.floor(ez);
        double dx = tx - ex;
        double dy = ty - ey;
        double dz = tz - ez;
        int sx = dx > 0 ? 1 : dx < 0 ? -1 : 0;
        int sy = dy > 0 ? 1 : dy < 0 ? -1 : 0;
        int sz = dz > 0 ? 1 : dz < 0 ? -1 : 0;
        double tdx = sx == 0 ? Double.MAX_VALUE : 1 / Math.abs(dx);
        double tdy = sy == 0 ? Double.MAX_VALUE : 1 / Math.abs(dy);
        double tdz = sz == 0 ? Double.MAX_VALUE : 1 / Math.abs(dz);
        double tmx = sx == 0 ? Double.MAX_VALUE : (sx > 0 ? x + 1 - ex : ex - x) * tdx;
        double tmy = sy == 0 ? Double.MAX_VALUE : (sy > 0 ? y + 1 - ey : ey - y) * tdy;
        double tmz = sz == 0 ? Double.MAX_VALUE : (sz > 0 ? z + 1 - ez : ez - z) * tdz;
        for (int i = 0; i < 32; i++) {
            if (x == gx && y == gy && z == gz) {
                return true;
            }
            if (i > 0 && Nav.shape(probe.entry(x, y, z)) != Nav.SHAPE_OPEN) {
                return false;
            }
            double next = Math.min(tmx, Math.min(tmy, tmz));
            if (next > 1) {
                return false;
            }
            if (next == tmx) {
                x += sx;
                tmx += tdx;
            } else if (next == tmy) {
                y += sy;
                tmy += tdy;
            } else {
                z += sz;
                tmz += tdz;
            }
        }
        return false;
    }
}
