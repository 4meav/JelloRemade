package com.mentalfrostbyte.jello.cosmetics;

/**
 * The halos, around (0, 0, 0) in the horizontal plane (model pixels, y down). Each is a real ring with a round tube
 * and smooth normals, coloured as if lit from inside (a pale core along the top, the colour deepening underneath), and
 * drawn full bright, so it reads the same in daylight, at night and in the Nether. Its glow is two soft see-through
 * sheets lit by nothing ({@link CosmeticPass#GLOW}): a flat ring of light round the tube, seen from above, and a short
 * band of light above and below it, seen from the side.
 * <ul>
 *   <li><b>Gold</b>: a smooth, polished ring.</li>
 *   <li><b>Ice</b>: a faceted ring with small crystals standing out round it.</li>
 *   <li><b>Rose</b>: two thin stems twisted round each other, with five buds.</li>
 * </ul>
 * About 300 to 450 vertices with the glow; {@code far} halves the ring's segments.
 */
final class HaloModel {
    static final float RADIUS = 4.7F;

    private HaloModel() {
    }

    private static float cos(double a) {
        return (float) Math.cos(a);
    }

    private static float sin(double a) {
        return (float) Math.sin(a);
    }

    static void draw(Mesh m, Cosmetic halo, boolean far, CosmeticPass pass, float glow) {
        switch (pass) {
            case CUTOUT -> {
                switch (halo.id()) {
                    case "ice" -> {
                        ring(m, halo, RADIUS, 0.55F, far ? 12 : 18, 6, false, 0.0F, 0.0F, 0);
                        crystals(m, halo, far);
                    }
                    case "rose" -> {
                        float r = 0.34F;
                        ring(m, halo, RADIUS, r, far ? 16 : 28, far ? 4 : 5, true, 0.42F, 5.0F, 0);
                        ring(m, halo, RADIUS, r, far ? 16 : 28, far ? 4 : 5, true, 0.42F, 5.0F, 1);
                        buds(m, halo, far);
                    }
                    default -> ring(m, halo, RADIUS, 0.6F, far ? 14 : 24, far ? 4 : 6, true, 0.0F, 0.0F, 0);
                }
            }
            case GLOW -> glow(m, halo, far, glow);
            default -> {
            }
        }
    }

    /** The colour of the tube at a point on its section: pale on top, the cosmetic's colour round the sides, deeper below. */
    private static int lit(Cosmetic halo, float up) {
        int top = CosmeticAtlas.mix(halo.light(), halo.accent(), 0.65F);
        int bottom = CosmeticAtlas.scale(halo.dark(), 0.86F);
        return up >= 0.0F ? CosmeticAtlas.mix(halo.light(), top, up) : CosmeticAtlas.mix(halo.light(), bottom, -up);
    }

    /**
     * A tube of radius {@code r} round a circle of radius {@code big}, {@code segments} round the ring and {@code sides}
     * round the tube. {@code smooth} gives every vertex its own normal (round), else each face is flat (cut stone).
     * {@code twist} > 0 winds the tube's centre round the circle {@code turns} times at that distance, offset by half a
     * turn for {@code strand} 1 (the rose's two stems).
     */
    private static void ring(Mesh m, Cosmetic halo, float big, float r, int segments, int sides, boolean smooth, float twist, float turns,
                             int strand) {
        float u = CosmeticAtlas.WHITE_U, v = CosmeticAtlas.WHITE_V;
        for (int i = 0; i < segments; i++) {
            for (int j = 0; j < sides; j++) {
                // the four corners: (i, j), (i + 1, j), (i + 1, j + 1), (i, j + 1)
                for (int corner = 0; corner < 4; corner++) {
                    int ci = i + (corner == 1 || corner == 2 ? 1 : 0);
                    int cj = j + (corner >= 2 ? 1 : 0);
                    double a = Math.PI * 2 * ci / segments;
                    double t = Math.PI * 2 * cj / sides;
                    double flatT = Math.PI * 2 * (j + 0.5) / sides;
                    float ca = cos(a), sa = sin(a);
                    // the centre of the tube, wound round the circle for a twisted strand
                    float phase = (float) (a * turns + strand * Math.PI);
                    float off = twist * cos(phase), lift = twist * sin(phase);
                    float cx = ca * (big + off), cz = sa * (big + off), cy = -lift;
                    float ct = cos(t), st = sin(t);
                    // section: out along the radius (ct) and up (st; model y is down)
                    float ox = ca * ct, oz = sa * ct, oy = -st;
                    float x = cx + ox * r, y = cy + oy * r, z = cz + oz * r;
                    float nxv, nyv, nzv;
                    if (smooth) {
                        nxv = ox;
                        nyv = oy;
                        nzv = oz;
                    } else {
                        float fct = cos(flatT), fst = sin(flatT);
                        double fa = Math.PI * 2 * (i + 0.5) / segments;
                        nxv = cos(fa) * fct;
                        nyv = -fst;
                        nzv = sin(fa) * fct;
                    }
                    m.vertex(x, y, z, lit(halo, smooth ? st : sin(flatT)), u, v, nxv, nyv, nzv);
                }
            }
        }
    }

    /** Eight small ice crystals standing out round the ring, alternately long and short, tilted up. */
    private static void crystals(Mesh m, Cosmetic halo, boolean far) {
        int n = far ? 4 : 8;
        float u = CosmeticAtlas.WHITE_U, v = CosmeticAtlas.WHITE_V;
        for (int k = 0; k < n; k++) {
            double a = Math.PI * 2 * (k + 0.25) / n;
            float ca = cos(a), sa = sin(a);
            float len = k % 2 == 0 ? 2.1F : 1.3F;
            float w = k % 2 == 0 ? 0.42F : 0.32F;
            // base on the ring, tip outwards and up
            float bx = ca * RADIUS, bz = sa * RADIUS;
            float tx = ca * (RADIUS + len * 0.75F), tz = sa * (RADIUS + len * 0.75F), ty = -len * 0.65F;
            // a four-sided point: corners round the base square (sideways, up, the other way, down)
            float px = -sa, pz = ca;
            for (int f = 0; f < 4; f++) {
                int g = (f + 1) % 4;
                float x0 = f == 0 ? bx + px * w : f == 2 ? bx - px * w : bx, y0 = f == 1 ? -w : f == 3 ? w : 0.0F, z0 = f == 0 ? bz + pz * w : f == 2 ? bz - pz * w : bz;
                float x1 = g == 0 ? bx + px * w : g == 2 ? bx - px * w : bx, y1 = g == 1 ? -w : g == 3 ? w : 0.0F, z1 = g == 0 ? bz + pz * w : g == 2 ? bz - pz * w : bz;
                int color = f % 2 == 0 ? CosmeticAtlas.mix(halo.light(), halo.accent(), 0.7F) : halo.dark();
                m.flat(x0, y0, z0, color, u, v, x1, y1, z1, color, u, v, tx, ty, tz, halo.accent(), u, v, tx, ty, tz, halo.accent(), u, v);
            }
        }
    }

    /** Five rose buds on the stems: a small closed bloom and a leaf. */
    private static void buds(Mesh m, Cosmetic halo, boolean far) {
        int n = far ? 3 : 5;
        int petal = CosmeticAtlas.scale(halo.dark(), 0.92F);
        int inner = CosmeticAtlas.mix(halo.dark(), 0xFFB0205A, 0.5F);
        int leaf = 0xFF4E9A4A;
        for (int k = 0; k < n; k++) {
            double a = Math.PI * 2 * k / n + 0.3;
            float x = cos(a) * RADIUS, z = sin(a) * RADIUS;
            m.cube(x, -0.45F, z, 1.15F, 1.05F, 1.15F, petal);
            m.cube(x, -0.95F, z, 0.7F, 0.5F, 0.7F, inner);
            if (!far) {
                float lx = cos(a + 0.2) * (RADIUS + 0.7F), lz = sin(a + 0.2) * (RADIUS + 0.7F);
                m.cube(lx, 0.15F, lz, 0.9F, 0.18F, 0.5F, leaf);
            }
        }
    }

    /**
     * The glow: a flat ring of light from just inside the tube to well outside it, and a short upright band round the tube
     * that fades above and below; both fade to clear at their edges. {@code strength} 0..1 (it breathes slowly).
     */
    private static void glow(Mesh m, Cosmetic halo, boolean far, float strength) {
        int segments = far ? 14 : 24;
        int color = CosmeticAtlas.mix(halo.light(), halo.dark(), 0.35F);
        float u = CosmeticAtlas.WHITE_U, v = CosmeticAtlas.WHITE_V;
        float inner = RADIUS - 1.6F, mid = RADIUS, outer = RADIUS + 2.6F;
        int core = alpha(color, 0.50F * strength), clear = alpha(color, 0.0F);
        float band = 1.7F;
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2 * i / segments, a1 = Math.PI * 2 * (i + 1) / segments;
            float c0 = cos(a0), s0 = sin(a0), c1 = cos(a1), s1 = sin(a1);
            // flat: inside half, then outside half (normals up; the glow pass is unlit anyway)
            m.vertex(c0 * inner, 0, s0 * inner, clear, u, v, 0, -1, 0);
            m.vertex(c1 * inner, 0, s1 * inner, clear, u, v, 0, -1, 0);
            m.vertex(c1 * mid, 0, s1 * mid, core, u, v, 0, -1, 0);
            m.vertex(c0 * mid, 0, s0 * mid, core, u, v, 0, -1, 0);
            m.vertex(c0 * mid, 0, s0 * mid, core, u, v, 0, -1, 0);
            m.vertex(c1 * mid, 0, s1 * mid, core, u, v, 0, -1, 0);
            m.vertex(c1 * outer, 0, s1 * outer, clear, u, v, 0, -1, 0);
            m.vertex(c0 * outer, 0, s0 * outer, clear, u, v, 0, -1, 0);
            // upright: above, then below
            int side = alpha(color, 0.42F * strength);
            float r = mid + 0.15F;
            m.vertex(c0 * r, -band, s0 * r, clear, u, v, c0, 0, s0);
            m.vertex(c1 * r, -band, s1 * r, clear, u, v, c1, 0, s1);
            m.vertex(c1 * r, 0, s1 * r, side, u, v, c1, 0, s1);
            m.vertex(c0 * r, 0, s0 * r, side, u, v, c0, 0, s0);
            m.vertex(c0 * r, 0, s0 * r, side, u, v, c0, 0, s0);
            m.vertex(c1 * r, 0, s1 * r, side, u, v, c1, 0, s1);
            m.vertex(c1 * r, band, s1 * r, clear, u, v, c1, 0, s1);
            m.vertex(c0 * r, band, s0 * r, clear, u, v, c0, 0, s0);
        }
    }

    static int alpha(int color, float a) {
        return Math.round(CosmeticAtlas.clamp(a, 0.0F, 1.0F) * 255.0F) << 24 | color & 0xFFFFFF;
    }

    /** The highest point of the halo above its centre, glow aside (for framing). */
    static float top(Cosmetic halo) {
        return "ice".equals(halo.id()) ? 1.4F : 0.8F;
    }
}
