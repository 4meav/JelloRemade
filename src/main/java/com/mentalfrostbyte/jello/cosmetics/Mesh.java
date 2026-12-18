package com.mentalfrostbyte.jello.cosmetics;

import org.joml.Vector3f;

/**
 * Writes the cosmetics' geometry as quads (four vertices each: position, colour, atlas UV, normal) to a {@link Sink}:
 * Minecraft's entity vertex consumer in game ({@link CosmeticsLayer}), or the offline renderer that bakes the
 * Wardrobe thumbnails. Coordinates are model pixels in whatever space the caller's pose is in. Plain shapes sample the
 * white corner of {@link CosmeticAtlas}, so their vertex colour is their colour; textured shapes take a sprite's UVs,
 * and the vertex colour tints the sprite. Entity lighting shades every face by its normal.
 * <p>
 * Nothing here allocates per call except {@link #plate}, which is kept for the pets and only runs on previews.
 */
final class Mesh {
    /** Where the vertices go. Every four calls make one quad, wound counter-clockwise seen from its front. */
    interface Sink {
        void vertex(float x, float y, float z, int argb, float u, float v, float nx, float ny, float nz);
    }

    private Sink sink;
    /** Extra multiplier on every colour's alpha (fades). */
    float alpha = 1.0F;
    /**
     * How far {@link #flat} tips face normals up (model -y) before lighting: thin surfaces such as wings stand on edge to
     * the sky, where Minecraft's entity light leaves them dim; a little lift lights their outer side like the top of a
     * wing and leaves the side facing in shaded.
     */
    float lift;
    private float nx;
    private float ny;
    private float nz;

    Mesh(Sink sink) {
        this.sink = sink;
    }

    /** Points this mesh at another sink (reused objects, no allocation per frame). */
    Mesh to(Sink sink) {
        this.sink = sink;
        this.alpha = 1.0F;
        this.lift = 0.0F;
        return this;
    }

    // ---- raw vertices ------------------------------------------------------------------------------------------------

    /** One vertex with its own normal (smooth shapes); call it four times per quad. */
    void vertex(float x, float y, float z, int color, float u, float v, float nx, float ny, float nz) {
        int a = this.alpha >= 1.0F ? color >>> 24 : Math.round((color >>> 24) * this.alpha);
        this.sink.vertex(x, y, z, a << 24 | color & 0xFFFFFF, u, v, nx, ny, nz);
    }

    /** Works out the face normal of a quad from its corners, for {@link #flat}; false for a degenerate quad. */
    private boolean faceNormal(float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3, float x4, float y4,
                               float z4) {
        // The cross product of the diagonals is the quad's normal, even for a triangle sent as a quad.
        float ax = x3 - x1, ay = y3 - y1, az = z3 - z1;
        float bx = x4 - x2, by = y4 - y2, bz = z4 - z2;
        float cx = ay * bz - az * by, cy = az * bx - ax * bz, cz = ax * by - ay * bx;
        float len = (float) Math.sqrt(cx * cx + cy * cy + cz * cz);
        if (len < 1.0E-6F) {
            return false;
        }
        cx /= len;
        cy /= len;
        cz /= len;
        if (this.lift != 0.0F) {
            cy -= this.lift;
            len = (float) Math.sqrt(cx * cx + cy * cy + cz * cz);
            cx /= len;
            cy /= len;
            cz /= len;
        }
        this.nx = cx;
        this.ny = cy;
        this.nz = cz;
        return true;
    }

    /** A textured quad with one colour per corner and a flat normal from its corners. */
    void flat(float x1, float y1, float z1, int c1, float u1, float v1,
              float x2, float y2, float z2, int c2, float u2, float v2,
              float x3, float y3, float z3, int c3, float u3, float v3,
              float x4, float y4, float z4, int c4, float u4, float v4) {
        if (!this.faceNormal(x1, y1, z1, x2, y2, z2, x3, y3, z3, x4, y4, z4)) {
            return;
        }
        float nx = this.nx, ny = this.ny, nz = this.nz;
        this.vertex(x1, y1, z1, c1, u1, v1, nx, ny, nz);
        this.vertex(x2, y2, z2, c2, u2, v2, nx, ny, nz);
        this.vertex(x3, y3, z3, c3, u3, v3, nx, ny, nz);
        this.vertex(x4, y4, z4, c4, u4, v4, nx, ny, nz);
    }

    // ---- plain shapes (the white texel) -------------------------------------------------------------------------------

    /** A quad with one colour per corner; the normal is worked out from the corners (counter-clockwise from the front). */
    void quad(float x1, float y1, float z1, int c1, float x2, float y2, float z2, int c2, float x3, float y3, float z3, int c3,
              float x4, float y4, float z4, int c4) {
        float u = CosmeticAtlas.WHITE_U, v = CosmeticAtlas.WHITE_V;
        this.flat(x1, y1, z1, c1, u, v, x2, y2, z2, c2, u, v, x3, y3, z3, c3, u, v, x4, y4, z4, c4, u, v);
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
     * the plane's normal, with an edge strip between them. (Pets only: it allocates.)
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
