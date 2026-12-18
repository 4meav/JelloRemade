package com.mentalfrostbyte.jello.module.impl.render.b5;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Turns a skin's outer layer into voxels: every visible pixel of an overlay box's faces becomes a one-pixel cube on the
 * outside of the body part, in the part's model space (pixels, Y down, as the player model has them). A cube shows only
 * the faces that nothing covers. Face layout as the game's own box unwrapping. Pure, for the tests.
 */
public final class SkinVoxels {
    /** Face bits, in the order of {@code Direction}: down, up, north, south, west, east (model space). */
    public static final int DOWN = 1;
    public static final int UP = 2;
    public static final int NORTH = 4;
    public static final int SOUTH = 8;
    public static final int WEST = 16;
    public static final int EAST = 32;
    /** Pixels fainter than this are holes. */
    static final int MIN_ALPHA = 26;

    /** An overlay box: its texture corner, its size and its model-space corner (the base part's box). */
    public record Box(int u, int v, int w, int h, int d, int x0, int y0, int z0) {
    }

    /** A voxel: its cell, the pixel it shows and the faces to draw. */
    public record Voxel(int x, int y, int z, int pu, int pv, int faces) {
    }

    // the player model's overlay boxes on a 64 x 64 skin, each on its base part's box
    public static final Box HAT = new Box(32, 0, 8, 8, 8, -4, -8, -4);
    public static final Box JACKET = new Box(16, 32, 8, 12, 4, -4, 0, -2);
    public static final Box RIGHT_SLEEVE = new Box(40, 32, 4, 12, 4, -3, -2, -2);
    public static final Box RIGHT_SLEEVE_SLIM = new Box(40, 32, 3, 12, 4, -2, -2, -2);
    public static final Box LEFT_SLEEVE = new Box(48, 48, 4, 12, 4, -1, -2, -2);
    public static final Box LEFT_SLEEVE_SLIM = new Box(48, 48, 3, 12, 4, -1, -2, -2);
    public static final Box RIGHT_PANTS = new Box(0, 32, 4, 12, 4, -2, 0, -2);
    public static final Box LEFT_PANTS = new Box(0, 48, 4, 12, 4, -2, 0, -2);

    private SkinVoxels() {
    }

    /** The voxels of {@code box} from an ARGB image {@code width} x {@code height}; none where the skin is too small. */
    public static List<Voxel> build(int[] argb, int width, int height, Box box) {
        int u = box.u(), v = box.v(), w = box.w(), h = box.h(), d = box.d();
        if (u + 2 * (w + d) > width || v + d + h > height) {
            return List.of();
        }
        List<int[]> cells = new ArrayList<>();
        // DOWN and UP: the top and bottom rectangles
        for (int j = 0; j < d; j++) {
            for (int i = 0; i < w; i++) {
                cells.add(new int[]{box.x0() + i, box.y0() - 1, box.z0() + d - 1 - j, u + d + i, v + j});
                cells.add(new int[]{box.x0() + i, box.y0() + h, box.z0() + d - 1 - j, u + d + w + i, v + j});
            }
        }
        for (int j = 0; j < h; j++) {
            int y = box.y0() + j;
            int pv = v + d + j;
            for (int i = 0; i < d; i++) {
                cells.add(new int[]{box.x0() - 1, y, box.z0() + d - 1 - i, u + i, pv});           // WEST
                cells.add(new int[]{box.x0() + w, y, box.z0() + i, u + d + w + i, pv});           // EAST
            }
            for (int i = 0; i < w; i++) {
                cells.add(new int[]{box.x0() + i, y, box.z0() - 1, u + d + i, pv});               // NORTH
                cells.add(new int[]{box.x0() + w - 1 - i, y, box.z0() + d, u + 2 * d + w + i, pv}); // SOUTH
            }
        }

        Set<Long> filled = new HashSet<>();
        List<int[]> solid = new ArrayList<>();
        for (int[] cell : cells) {
            int alpha = argb[cell[4] * width + cell[3]] >>> 24;
            if (alpha >= MIN_ALPHA && filled.add(key(cell[0], cell[1], cell[2]))) {
                solid.add(cell);
            }
        }
        List<Voxel> voxels = new ArrayList<>(solid.size());
        for (int[] c : solid) {
            int faces = 0;
            faces |= open(filled, box, c[0], c[1] - 1, c[2]) ? DOWN : 0;
            faces |= open(filled, box, c[0], c[1] + 1, c[2]) ? UP : 0;
            faces |= open(filled, box, c[0], c[1], c[2] - 1) ? NORTH : 0;
            faces |= open(filled, box, c[0], c[1], c[2] + 1) ? SOUTH : 0;
            faces |= open(filled, box, c[0] - 1, c[1], c[2]) ? WEST : 0;
            faces |= open(filled, box, c[0] + 1, c[1], c[2]) ? EAST : 0;
            if (faces != 0) {
                voxels.add(new Voxel(c[0], c[1], c[2], c[3], c[4], faces));
            }
        }
        return voxels;
    }

    /** A face shows unless another voxel or the body part itself is right behind it. */
    private static boolean open(Set<Long> filled, Box box, int x, int y, int z) {
        boolean inPart = x >= box.x0() && x < box.x0() + box.w() && y >= box.y0() && y < box.y0() + box.h()
                && z >= box.z0() && z < box.z0() + box.d();
        return !inPart && !filled.contains(key(x, y, z));
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0xFFFFF) << 40) | ((long) (y & 0xFFFFF) << 20) | (z & 0xFFFFF);
    }
}
