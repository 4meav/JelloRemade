package com.mentalfrostbyte.jello.module.impl.render.worldrender;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Shapes the world modules need on {@link Ui6World} that it does not draw itself: boxes under a transform, and
 * triangles that do not show from behind (the old world pass left back faces out, the canvas draws both sides).
 */
public final class WorldShapes {
    private WorldShapes() {
    }

    /** As {@code glRotatef}: degrees about an axis of any length; no turn about a zero axis. */
    public static Matrix4f rotate(Matrix4f transform, float degrees, float x, float y, float z) {
        float length = (float) Math.sqrt(x * x + y * y + z * z);
        return length == 0.0F ? transform
                : transform.rotate((float) Math.toRadians(degrees), x / length, y / length, z / length);
    }

    public static void vertex(Ui6World world, Vector3f at, int color) {
        world.vertex(at.x, at.y, at.z, color);
    }

    /**
     * Adds a triangle whose front is the side its corners run counter-clockwise on, or nothing when the camera is behind
     * it. Camera-relative corners; call between {@code start(TRIANGLES)} and {@code end()}.
     */
    public static void triangle(Ui6World world, Vector3f a, Vector3f b, Vector3f c, int colorA, int colorB, int colorC) {
        Vector3f normal = new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a));
        if (normal.dot(a) < 0.0F) {
            vertex(world, a, colorA);
            vertex(world, b, colorB);
            vertex(world, c, colorC);
        }
    }

    /** The six faces of a box in the transform's own space. */
    public static void box(Ui6World world, Matrix4f transform, AABB box, int color) {
        Vector3f[] v = corners(transform, box);
        world.start(Ui6World.Mode.QUADS);
        for (int[] face : new int[][]{{0, 1, 2, 3}, {4, 5, 6, 7}, {0, 1, 5, 4}, {3, 2, 6, 7}, {0, 3, 7, 4}, {1, 2, 6, 5}}) {
            for (int corner : face) {
                vertex(world, v[corner], color);
            }
        }
        world.end();
    }

    /** The twelve edges of a box in the transform's own space. */
    public static void wireBox(Ui6World world, Matrix4f transform, AABB box, int color) {
        Vector3f[] v = corners(transform, box);
        world.start(Ui6World.Mode.LINES);
        for (int[] edge : new int[][]{{0, 1}, {1, 5}, {5, 4}, {4, 0}, {3, 2}, {2, 6}, {6, 7}, {7, 3}, {0, 3}, {1, 2}, {5, 6}, {4, 7}}) {
            vertex(world, v[edge[0]], color);
            vertex(world, v[edge[1]], color);
        }
        world.end();
    }

    /** 0-3 are the z = min face, going (minX, minY), (maxX, minY), (maxX, maxY), (minX, maxY); 4-7 the same at z = max. */
    private static Vector3f[] corners(Matrix4f transform, AABB box) {
        Vector3f[] v = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            double x = (i & 3) == 1 || (i & 3) == 2 ? box.maxX : box.minX;
            double y = (i & 3) >= 2 ? box.maxY : box.minY;
            double z = i >= 4 ? box.maxZ : box.minZ;
            v[i] = transform.transformPosition(new Vector3f((float) x, (float) y, (float) z));
        }
        return v;
    }
}
