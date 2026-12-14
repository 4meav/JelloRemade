package com.mentalfrostbyte.jello.cosmetics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Vector3f;

/**
 * Writes vertex-coloured boxes and flat shapes into an entity vertex consumer (position, colour, UV on the white
 * texture, overlay, light, normal). Coordinates are model pixels in whatever space the pose is in; entity lighting
 * shades each face by its normal, so plain colours still read as solid shapes.
 */
final class Mesh {
    private final PoseStack.Pose pose;
    private final VertexConsumer out;
    private final int light;
    private final int overlay;
    private final Vector3f normal = new Vector3f();
    /** Extra multiplier on every colour's alpha (fades). */
    float alpha = 1.0F;

    Mesh(PoseStack.Pose pose, VertexConsumer out, int light, int overlay) {
        this.pose = pose;
        this.out = out;
        this.light = light;
        this.overlay = overlay;
    }

    private void vertex(float x, float y, float z, int color, float nx, float ny, float nz) {
        int a = Math.round((color >>> 24) * this.alpha);
        this.out.addVertex(this.pose, x, y, z)
                .setColor(color >> 16 & 0xFF, color >> 8 & 0xFF, color & 0xFF, a)
                .setUv(0.5F, 0.5F)
                .setOverlay(this.overlay)
                .setLight(this.light)
                .setNormal(this.pose, nx, ny, nz);
    }

    /** A quad with one colour per corner; the normal is worked out from the corners (counter-clockwise from the front). */
    void quad(float x1, float y1, float z1, int c1, float x2, float y2, float z2, int c2, float x3, float y3, float z3, int c3,
              float x4, float y4, float z4, int c4) {
        Vector3f n = this.normal.set(x2 - x1, y2 - y1, z2 - z1).cross(x4 - x1, y4 - y1, z4 - z1);
        if (n.lengthSquared() < 1.0E-12F) {
            n.set(x3 - x2, y3 - y2, z3 - z2).cross(x1 - x2, y1 - y2, z1 - z2);
        }
        if (n.lengthSquared() < 1.0E-12F) {
            return;
        }
        n.normalize();
        float nx = n.x, ny = n.y, nz = n.z;
        this.vertex(x1, y1, z1, c1, nx, ny, nz);
        this.vertex(x2, y2, z2, c2, nx, ny, nz);
        this.vertex(x3, y3, z3, c3, nx, ny, nz);
        this.vertex(x4, y4, z4, c4, nx, ny, nz);
    }

    void quad(float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3, float x4, float y4, float z4,
              int color) {
        this.quad(x1, y1, z1, color, x2, y2, z2, color, x3, y3, z3, color, x4, y4, z4, color);
    }

    /** A triangle (sent as a quad with its last corner doubled). */
    void tri(float x1, float y1, float z1, int c1, float x2, float y2, float z2, int c2, float x3, float y3, float z3, int c3) {
        this.quad(x1, y1, z1, c1, x2, y2, z2, c2, x3, y3, z3, c3, x3, y3, z3, c3);
    }

    /** An axis-aligned box from (x0, y0, z0) to (x1, y1, z1). */
    void box(float x0, float y0, float z0, float x1, float y1, float z1, int color) {
        this.box(x0, y0, z0, x1, y1, z1, color, color);
    }

    /** A box whose upper face and sides take {@code top} and the rest {@code bottom} (model y points down). */
    void box(float x0, float y0, float z0, float x1, float y1, float z1, int top, int bottom) {
        // -y (up in model space)
        this.quad(x0, y0, z0, top, x1, y0, z0, top, x1, y0, z1, top, x0, y0, z1, top);
        // +y
        this.quad(x0, y1, z1, bottom, x1, y1, z1, bottom, x1, y1, z0, bottom, x0, y1, z0, bottom);
        // -z
        this.quad(x0, y1, z0, bottom, x1, y1, z0, bottom, x1, y0, z0, top, x0, y0, z0, top);
        // +z
        this.quad(x1, y1, z1, bottom, x0, y1, z1, bottom, x0, y0, z1, top, x1, y0, z1, top);
        // -x
        this.quad(x0, y1, z1, bottom, x0, y1, z0, bottom, x0, y0, z0, top, x0, y0, z1, top);
        // +x
        this.quad(x1, y1, z0, bottom, x1, y1, z1, bottom, x1, y0, z1, top, x1, y0, z0, top);
    }

    /** A box centred on (cx, cy, cz). */
    void cube(float cx, float cy, float cz, float sx, float sy, float sz, int color) {
        this.box(cx - sx / 2.0F, cy - sy / 2.0F, cz - sz / 2.0F, cx + sx / 2.0F, cy + sy / 2.0F, cz + sz / 2.0F, color);
    }

    /**
     * A flat shape in a plane, both faces: {@code xy} are 2D points (a convex fan from the first one), mapped to 3D as
     * {@code origin + u * a + v * b}; each point has its own colour. The two faces sit {@code thickness} apart along
     * the plane's normal, with an edge strip between them.
     */
    void plate(float[] xy, int[] colors, Vector3f origin, Vector3f a, Vector3f b, float thickness, int edge) {
        int n = xy.length / 2;
        Vector3f nrm = new Vector3f(a).cross(b).normalize().mul(thickness / 2.0F);
        float[] px = new float[n], py = new float[n], pz = new float[n];
        for (int i = 0; i < n; i++) {
            px[i] = origin.x + a.x * xy[2 * i] + b.x * xy[2 * i + 1];
            py[i] = origin.y + a.y * xy[2 * i] + b.y * xy[2 * i + 1];
            pz[i] = origin.z + a.z * xy[2 * i] + b.z * xy[2 * i + 1];
        }
        for (int i = 1; i + 1 < n; i++) {
            // front (+normal) and back (-normal), opposite windings
            this.tri(px[0] + nrm.x, py[0] + nrm.y, pz[0] + nrm.z, colors[0],
                    px[i] + nrm.x, py[i] + nrm.y, pz[i] + nrm.z, colors[i],
                    px[i + 1] + nrm.x, py[i + 1] + nrm.y, pz[i + 1] + nrm.z, colors[i + 1]);
            this.tri(px[0] - nrm.x, py[0] - nrm.y, pz[0] - nrm.z, colors[0],
                    px[i + 1] - nrm.x, py[i + 1] - nrm.y, pz[i + 1] - nrm.z, colors[i + 1],
                    px[i] - nrm.x, py[i] - nrm.y, pz[i] - nrm.z, colors[i]);
        }
        if (thickness > 0.0F && edge != 0) {
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                this.quad(px[i] + nrm.x, py[i] + nrm.y, pz[i] + nrm.z, px[j] + nrm.x, py[j] + nrm.y, pz[j] + nrm.z,
                        px[j] - nrm.x, py[j] - nrm.y, pz[j] - nrm.z, px[i] - nrm.x, py[i] - nrm.y, pz[i] - nrm.z, edge);
            }
        }
    }
}
