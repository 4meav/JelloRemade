package com.mentalfrostbyte.jello.cosmetics;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The vertices of the parts that never move inside their own space (a hat, a halo's ring), recorded once per cosmetic
 * and detail level and replayed every frame, instead of working the shapes out again (the halo's ring alone is a few
 * thousand trig calls). Replaying hands the sink exactly the values the model code would have sent. Render thread.
 */
final class StaticGeometry implements Mesh.Sink {
    /** Per cosmetic: [hat, (unused), ring, ring far]. A hat draws the same near and far. */
    private static final Map<Cosmetic, StaticGeometry[]> CACHE = new IdentityHashMap<>();

    private float[] data = new float[8 * 256];
    private int[] colors = new int[256];
    private int count;

    private StaticGeometry() {
    }

    /** The recorded hat ({@link CosmeticModels#hat}). */
    static StaticGeometry hat(Cosmetic hat) {
        return get(hat, 0);
    }

    /** The recorded opaque halo ({@link HaloModel#draw} in the cut-out pass). */
    static StaticGeometry ring(Cosmetic halo, boolean far) {
        return get(halo, far ? 3 : 2);
    }

    private static StaticGeometry get(Cosmetic cosmetic, int slot) {
        StaticGeometry[] slots = CACHE.computeIfAbsent(cosmetic, c -> new StaticGeometry[4]);
        StaticGeometry geometry = slots[slot];
        if (geometry == null) {
            geometry = new StaticGeometry();
            Mesh mesh = new Mesh(geometry);
            if (slot == 0) {
                CosmeticModels.hat(mesh, cosmetic);
            } else {
                HaloModel.draw(mesh, cosmetic, slot == 3, CosmeticPass.CUTOUT, 0.0F);
            }
            geometry.trim();
            slots[slot] = geometry;
        }
        return geometry;
    }

    @Override
    public void vertex(float x, float y, float z, int argb, float u, float v, float nx, float ny, float nz) {
        if (this.count == this.colors.length) {
            this.colors = Arrays.copyOf(this.colors, this.count * 2);
            this.data = Arrays.copyOf(this.data, this.count * 2 * 8);
        }
        int i = this.count * 8;
        this.data[i] = x;
        this.data[i + 1] = y;
        this.data[i + 2] = z;
        this.data[i + 3] = u;
        this.data[i + 4] = v;
        this.data[i + 5] = nx;
        this.data[i + 6] = ny;
        this.data[i + 7] = nz;
        this.colors[this.count++] = argb;
    }

    private void trim() {
        this.data = Arrays.copyOf(this.data, this.count * 8);
        this.colors = Arrays.copyOf(this.colors, this.count);
    }

    int vertexCount() {
        return this.count;
    }

    /** Sends every recorded vertex to {@code sink}, in order. */
    void replay(Mesh.Sink sink) {
        float[] d = this.data;
        int[] c = this.colors;
        for (int k = 0, i = 0; k < this.count; k++, i += 8) {
            sink.vertex(d[i], d[i + 1], d[i + 2], c[k], d[i + 3], d[i + 4], d[i + 5], d[i + 6], d[i + 7]);
        }
    }
}
