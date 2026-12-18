package com.mentalfrostbyte.jello.cosmetics;

import java.util.Arrays;

/**
 * A small software renderer for cosmetic meshes, so the Wardrobe thumbnails are pictures of the real models. It follows
 * Minecraft's entity shader: each vertex is lit by two fixed lights from its normal ({@code 0.4 + 0.6 * (L0.N + L1.N)}),
 * a face seen from behind takes the light of the opposite normal, the atlas is sampled nearest and cut out below alpha
 * 0.1, and everything but full-bright geometry is multiplied by a light-map colour. See-through and glow triangles are
 * sorted back to front and blended over the opaque ones without writing depth.
 * <p>
 * Positions arrive in model space (pixels, y down, the player facing -z); the camera orbits the model.
 */
final class CosmeticRaster implements Mesh.Sink {
    private static final int STRIDE = 13;
    private static final float[] L0 = norm(0.2F, 1.0F, -0.7F);
    private static final float[] L1 = norm(-0.2F, 1.0F, 0.7F);

    private float[] vertices = new float[STRIDE * 4096];
    private int count;
    private CosmeticPass pass = CosmeticPass.CUTOUT;
    private boolean bright;
    private float offX, offY, offZ;
    /** Rotation of the incoming geometry about the model's y axis (radians). */
    private float spinCos = 1.0F, spinSin = 0.0F;
    /** Textures: 0 is the atlas; others are added with {@link #texture}. */
    private final java.util.List<int[]> textures = new java.util.ArrayList<>(java.util.List.of(CosmeticAtlas.pixels()));
    private final java.util.List<int[]> sizes = new java.util.ArrayList<>(java.util.List.of(new int[]{CosmeticAtlas.SIZE, CosmeticAtlas.SIZE}));
    private int texture;

    // camera
    float yaw;
    float pitch;
    /** Screen pixels per model pixel. */
    float scale = 10.0F;
    /** The model point at the middle of the picture. */
    float centerX, centerY, centerZ;
    /** 0 for a flat projection; otherwise the camera's distance in model pixels. */
    float perspective;
    /** Light-map colour (0..1) for geometry that is not full bright: daylight, night, the Nether. */
    float mapR = 1.0F, mapG = 1.0F, mapB = 1.0F;

    private static float[] norm(float x, float y, float z) {
        float l = (float) Math.sqrt(x * x + y * y + z * z);
        return new float[]{x / l, y / l, z / l};
    }

    /** Clears the geometry. */
    void reset() {
        this.count = 0;
        while (this.textures.size() > 1) {
            this.textures.remove(this.textures.size() - 1);
            this.sizes.remove(this.sizes.size() - 1);
        }
        this.offX = this.offY = this.offZ = 0.0F;
        this.spinCos = 1.0F;
        this.spinSin = 0.0F;
    }

    /** The pass and lighting of the vertices that follow, on the atlas. */
    void begin(CosmeticPass pass, boolean fullBright) {
        this.pass = pass;
        this.bright = fullBright;
        this.texture = 0;
    }

    /** Draws the vertices that follow with another texture (ARGB rows), until the next {@link #begin}. */
    void texture(int[] pixels, int w, int h) {
        this.textures.add(pixels);
        this.sizes.add(new int[]{w, h});
        this.texture = this.textures.size() - 1;
    }

    /** Moves (then nothing else) the vertices that follow. */
    void offset(float x, float y, float z) {
        this.offX = x;
        this.offY = y;
        this.offZ = z;
    }

    void spin(float radians) {
        this.spinCos = (float) Math.cos(radians);
        this.spinSin = (float) Math.sin(radians);
    }

    int vertexCount() {
        return this.count;
    }

    @Override
    public void vertex(float x, float y, float z, int argb, float u, float v, float nx, float ny, float nz) {
        if ((this.count + 1) * STRIDE > this.vertices.length) {
            this.vertices = Arrays.copyOf(this.vertices, this.vertices.length * 2);
        }
        float rx = x * this.spinCos - z * this.spinSin, rz = x * this.spinSin + z * this.spinCos;
        float rnx = nx * this.spinCos - nz * this.spinSin, rnz = nx * this.spinSin + nz * this.spinCos;
        int o = this.count++ * STRIDE;
        float[] b = this.vertices;
        b[o] = rx + this.offX;
        b[o + 1] = y + this.offY;
        b[o + 2] = rz + this.offZ;
        b[o + 3] = u;
        b[o + 4] = v;
        b[o + 5] = rnx;
        b[o + 6] = ny;
        b[o + 7] = rnz;
        b[o + 8] = (argb >> 16 & 255) / 255.0F;
        b[o + 9] = (argb >> 8 & 255) / 255.0F;
        b[o + 10] = (argb & 255) / 255.0F;
        b[o + 11] = (argb >>> 24) / 255.0F;
        b[o + 12] = this.texture * 8 + this.pass.ordinal() * 2 + (this.bright ? 1 : 0);
    }

    // ---- camera ----------------------------------------------------------------------------------------------------

    private float rX, rY, rZ, uX, uY, uZ, dX, dY, dZ;

    private void setupCamera() {
        double yw = Math.toRadians(this.yaw), pt = Math.toRadians(this.pitch);
        // entity space: model (x, y, z) -> (x, -y, -z), the player facing +z; d points from the target to the camera
        this.dX = (float) (Math.cos(pt) * Math.sin(yw));
        this.dY = (float) Math.sin(pt);
        this.dZ = (float) (Math.cos(pt) * Math.cos(yw));
        // r = up x d
        float rx = this.dZ, rz = -this.dX;
        float rl = (float) Math.sqrt(rx * rx + rz * rz);
        this.rX = rx / rl;
        this.rY = 0.0F;
        this.rZ = rz / rl;
        // u = d x r
        this.uX = this.dY * this.rZ - this.dZ * this.rY;
        this.uY = this.dZ * this.rX - this.dX * this.rZ;
        this.uZ = this.dX * this.rY - this.dY * this.rX;
    }

    /** The screen bounds of the geometry with the current camera (model pixels, before scaling): minX, minY, maxX, maxY. */
    float[] bounds() {
        this.setupCamera();
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < this.count; i++) {
            int o = i * STRIDE;
            float ex = this.vertices[o] - this.centerX, ey = -(this.vertices[o + 1] - this.centerY), ez = -(this.vertices[o + 2] - this.centerZ);
            float sx = ex * this.rX + ey * this.rY + ez * this.rZ;
            float sy = ex * this.uX + ey * this.uY + ez * this.uZ;
            float k = this.persp(ex * this.dX + ey * this.dY + ez * this.dZ);
            minX = Math.min(minX, sx * k);
            maxX = Math.max(maxX, sx * k);
            minY = Math.min(minY, -sy * k);
            maxY = Math.max(maxY, -sy * k);
        }
        return new float[]{minX, minY, maxX, maxY};
    }

    private float persp(float depth) {
        return this.perspective <= 0.0F ? 1.0F : this.perspective / Math.max(1.0F, this.perspective - depth);
    }

    /** Points the camera at the middle of the geometry and scales it to fill {@code fill} of a square picture {@code size} wide. */
    void fit(int size, float fill) {
        for (int pass = 0; pass < 3; pass++) {
            float[] b = this.bounds();
            float w = b[2] - b[0], h = b[3] - b[1];
            // move the centre so the bounds are symmetric (in screen terms, then back into model space)
            float mx = (b[0] + b[2]) / 2.0F, my = (b[1] + b[3]) / 2.0F;
            // screen x runs along r and screen y (down) along -u, in entity space, which flips model y and z
            float ex = mx * this.rX - my * this.uX, ey = mx * this.rY - my * this.uY, ez = mx * this.rZ - my * this.uZ;
            this.centerX += ex;
            this.centerY -= ey;
            this.centerZ -= ez;
            this.scale = size * fill / Math.max(w, h);
        }
    }

    // ---- rendering --------------------------------------------------------------------------------------------------

    /** Renders at {@code size} square with {@code ss} x {@code ss} samples a pixel; ARGB, straight alpha, clear background. */
    int[] render(int size, int ss) {
        this.setupCamera();
        int big = size * ss;
        float[] cr = new float[big * big], cg = new float[big * big], cb = new float[big * big], ca = new float[big * big];
        float[] depth = new float[big * big];
        Arrays.fill(depth, -Float.MAX_VALUE);

        int quads = this.count / 4;
        float[] sx = new float[this.count], sy = new float[this.count], sz = new float[this.count];
        float[] front = new float[this.count * 3], back = new float[this.count * 3];
        float half = big / 2.0F, k = this.scale * ss;
        for (int i = 0; i < this.count; i++) {
            int o = i * STRIDE;
            float ex = this.vertices[o] - this.centerX, ey = -(this.vertices[o + 1] - this.centerY), ez = -(this.vertices[o + 2] - this.centerZ);
            float d = ex * this.dX + ey * this.dY + ez * this.dZ;
            float p = this.persp(d);
            sx[i] = half + (ex * this.rX + ey * this.rY + ez * this.rZ) * k * p;
            sy[i] = half - (ex * this.uX + ey * this.uY + ez * this.uZ) * k * p;
            sz[i] = d;
            float nx = this.vertices[o + 5], ny = -this.vertices[o + 6], nz = -this.vertices[o + 7];
            // the glow pass draws like Minecraft's "eyes": no shading by the lights at all
            boolean unlit = ((int) this.vertices[o + 12] >> 1 & 3) == CosmeticPass.GLOW.ordinal();
            float lf = unlit ? 1.0F : light(nx, ny, nz), lb = unlit ? 1.0F : light(-nx, -ny, -nz);
            for (int c = 0; c < 3; c++) {
                front[i * 3 + c] = this.vertices[o + 8 + c] * lf;
                back[i * 3 + c] = this.vertices[o + 8 + c] * lb;
            }
        }

        // opaque first, then the see-through triangles back to front
        int[] order = new int[quads * 2];
        float[] key = new float[quads * 2];
        int blended = 0;
        for (int q = 0; q < quads; q++) {
            int flags = (int) this.vertices[q * 4 * STRIDE + 12];
            if ((flags >> 1 & 3) == CosmeticPass.CUTOUT.ordinal()) {
                this.triangle(q * 4, q * 4 + 1, q * 4 + 2, sx, sy, sz, front, back, cr, cg, cb, ca, depth, big, false);
                this.triangle(q * 4, q * 4 + 2, q * 4 + 3, sx, sy, sz, front, back, cr, cg, cb, ca, depth, big, false);
            } else {
                for (int t = 0; t < 2; t++) {
                    int a = q * 4, b = q * 4 + 1 + t, c = q * 4 + 2 + t;
                    order[blended] = q * 2 + t;
                    key[blended++] = (sz[a] + sz[b] + sz[c]) / 3.0F;
                }
            }
        }
        Integer[] idx = new Integer[blended];
        for (int i = 0; i < blended; i++) {
            idx[i] = i;
        }
        Arrays.sort(idx, (x, y) -> Float.compare(key[x], key[y]));
        for (Integer i : idx) {
            int tri = order[i], q = tri / 2, t = tri % 2;
            this.triangle(q * 4, q * 4 + 1 + t, q * 4 + 2 + t, sx, sy, sz, front, back, cr, cg, cb, ca, depth, big, true);
        }

        // down to size: average the premultiplied samples
        int[] out = new int[size * size];
        float n = ss * ss;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float r = 0, g = 0, b = 0, a = 0;
                for (int j = 0; j < ss; j++) {
                    for (int i = 0; i < ss; i++) {
                        int s = (y * ss + j) * big + x * ss + i;
                        r += cr[s];
                        g += cg[s];
                        b += cb[s];
                        a += ca[s];
                    }
                }
                a /= n;
                if (a <= 0.0F) {
                    continue;
                }
                out[y * size + x] = argb(r / n / a, g / n / a, b / n / a, a);
            }
        }
        return out;
    }

    static int argb(float r, float g, float b, float a) {
        return Math.round(clamp(a) * 255) << 24 | Math.round(clamp(r) * 255) << 16 | Math.round(clamp(g) * 255) << 8 | Math.round(clamp(b) * 255);
    }

    private static float clamp(float v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    private static float light(float nx, float ny, float nz) {
        float l = Math.max(0.0F, L0[0] * nx + L0[1] * ny + L0[2] * nz) + Math.max(0.0F, L1[0] * nx + L1[1] * ny + L1[2] * nz);
        return Math.min(1.0F, l * 0.6F + 0.4F);
    }

    private void triangle(int a, int b, int c, float[] sx, float[] sy, float[] sz, float[] front, float[] back, float[] cr, float[] cg, float[] cb,
                          float[] ca, float[] depth, int big, boolean blend) {
        float x0 = sx[a], y0 = sy[a], x1 = sx[b], y1 = sy[b], x2 = sx[c], y2 = sy[c];
        float area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0);
        if (Math.abs(area) < 1.0E-6F) {
            return;
        }
        // screen y points down, so a counter-clockwise (front) triangle has a negative area here
        boolean facing = area < 0.0F;
        float[] lit = facing ? front : back;
        int flags = (int) this.vertices[a * STRIDE + 12];
        boolean bright = (flags & 1) != 0;
        float mr = bright ? 1.0F : this.mapR, mg = bright ? 1.0F : this.mapG, mb = bright ? 1.0F : this.mapB;
        int minX = Math.max(0, (int) Math.floor(Math.min(x0, Math.min(x1, x2))));
        int maxX = Math.min(big - 1, (int) Math.ceil(Math.max(x0, Math.max(x1, x2))));
        int minY = Math.max(0, (int) Math.floor(Math.min(y0, Math.min(y1, y2))));
        int maxY = Math.min(big - 1, (int) Math.ceil(Math.max(y0, Math.max(y1, y2))));
        float[] vb = this.vertices;
        int[] tex = this.textures.get(flags >> 3);
        int tw = this.sizes.get(flags >> 3)[0], th = this.sizes.get(flags >> 3)[1];
        for (int y = minY; y <= maxY; y++) {
            float py = y + 0.5F;
            for (int x = minX; x <= maxX; x++) {
                float px = x + 0.5F;
                float w0 = ((x1 - px) * (y2 - py) - (x2 - px) * (y1 - py)) / area;
                float w1 = ((x2 - px) * (y0 - py) - (x0 - px) * (y2 - py)) / area;
                float w2 = 1.0F - w0 - w1;
                if (w0 < 0 || w1 < 0 || w2 < 0) {
                    continue;
                }
                float z = w0 * sz[a] + w1 * sz[b] + w2 * sz[c];
                int s = y * big + x;
                if (z < depth[s] - 1.0E-4F) {
                    continue;
                }
                float u = w0 * vb[a * STRIDE + 3] + w1 * vb[b * STRIDE + 3] + w2 * vb[c * STRIDE + 3];
                float v = w0 * vb[a * STRIDE + 4] + w1 * vb[b * STRIDE + 4] + w2 * vb[c * STRIDE + 4];
                int tx = Math.min(tw - 1, Math.max(0, (int) (u * tw)));
                int ty = Math.min(th - 1, Math.max(0, (int) (v * th)));
                int texel = tex[ty * tw + tx];
                float alpha = (texel >>> 24) / 255.0F * (w0 * vb[a * STRIDE + 11] + w1 * vb[b * STRIDE + 11] + w2 * vb[c * STRIDE + 11]);
                if (alpha < 0.1F && !blend) {
                    continue;
                }
                if (alpha < 0.004F) {
                    continue;
                }
                float r = (texel >> 16 & 255) / 255.0F * (w0 * lit[a * 3] + w1 * lit[b * 3] + w2 * lit[c * 3]) * mr;
                float g = (texel >> 8 & 255) / 255.0F * (w0 * lit[a * 3 + 1] + w1 * lit[b * 3 + 1] + w2 * lit[c * 3 + 1]) * mg;
                float bl = (texel & 255) / 255.0F * (w0 * lit[a * 3 + 2] + w1 * lit[b * 3 + 2] + w2 * lit[c * 3 + 2]) * mb;
                if (blend) {
                    // premultiplied "over"
                    cr[s] = r * alpha + cr[s] * (1 - alpha);
                    cg[s] = g * alpha + cg[s] * (1 - alpha);
                    cb[s] = bl * alpha + cb[s] * (1 - alpha);
                    ca[s] = alpha + ca[s] * (1 - alpha);
                } else {
                    cr[s] = r;
                    cg[s] = g;
                    cb[s] = bl;
                    ca[s] = 1.0F;
                    depth[s] = z;
                }
            }
        }
    }

    /**
     * Counts quads whose winding disagrees with their vertex normals (lit from the wrong side in game), ignoring
     * degenerate ones; for the tests.
     */
    int windingMismatches() {
        int bad = 0;
        for (int q = 0; q < this.count / 4; q++) {
            int o = q * 4 * STRIDE;
            float[] b = this.vertices;
            float ax = b[o + 2 * STRIDE] - b[o], ay = b[o + 2 * STRIDE + 1] - b[o + 1], az = b[o + 2 * STRIDE + 2] - b[o + 2];
            float bx = b[o + 3 * STRIDE] - b[o + STRIDE], by = b[o + 3 * STRIDE + 1] - b[o + STRIDE + 1], bz = b[o + 3 * STRIDE + 2] - b[o + STRIDE + 2];
            float cx = ay * bz - az * by, cy = az * bx - ax * bz, cz = ax * by - ay * bx;
            float len = (float) Math.sqrt(cx * cx + cy * cy + cz * cz);
            if (len < 1.0E-4F) {
                continue;
            }
            float nx = 0, ny = 0, nz = 0;
            for (int i = 0; i < 4; i++) {
                nx += b[o + i * STRIDE + 5];
                ny += b[o + i * STRIDE + 6];
                nz += b[o + i * STRIDE + 7];
            }
            if ((cx * nx + cy * ny + cz * nz) / len < -0.05F) {
                bad++;
            }
        }
        return bad;
    }
}
