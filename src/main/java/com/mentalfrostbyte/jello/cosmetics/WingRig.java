package com.mentalfrostbyte.jello.cosmetics;

/**
 * The wings, as jointed models in body space (model pixels: y down, the back at z = 2, +x the player's left). Each wing
 * has a skeleton in its own plane (shoulder, elbow, wrist, tip) that bends with {@link WingPose}: folded, the arm
 * rises over the shoulder and the hand runs down the back; open, it reaches out and the flight feathers fan.
 * <ul>
 *   <li><b>Bird wings</b> (Feather, Leaf, Ember, Frost): seven primaries on the hand, six secondaries on the forearm and
 *   two tertials on the upper arm, each a textured blade of its own, layered at different depths; two bands of covert
 *   feathers lie over their roots, the front one thick enough to round the leading edge. Leaf uses leaves, Ember
 *   flames (lit by nothing, so they glow at night), Frost shards of ice with a raised ridge (see-through).</li>
 *   <li><b>Dragon</b>: an arm and three long fingers of tapered bone, a claw at the wrist, and membrane panels between
 *   the fingers and down to the waist that billow when open and fold into a narrow cloak.</li>
 *   <li><b>Butterfly</b>: a fore and a hind wing on a hinge at the spine, each a slightly cupped panel, that bask open
 *   and shut on the ground and flutter fast in the air.</li>
 * </ul>
 * About 200 to 330 vertices a wing, written straight to the {@link Mesh} with no allocation (static scratch: render
 * thread only, and the thumbnail baker, which is single-threaded).
 */
final class WingRig {
    private WingRig() {
    }

    /** True for the wings drawn see-through. */
    static boolean translucent(Cosmetic wings) {
        return "frost".equals(wings.model());
    }

    /** True for the wings that light themselves (drawn full bright). */
    static boolean glows(Cosmetic wings) {
        return "ember".equals(wings.model());
    }

    /** The pass the wings draw in. */
    static CosmeticPass pass(Cosmetic wings) {
        return translucent(wings) ? CosmeticPass.TRANSLUCENT : CosmeticPass.CUTOUT;
    }

    // ---- the wing's plane, for the side being drawn ------------------------------------------------------------------

    /** Out along the wing, up, and the plane's normal (away from the back), and the shoulder. */
    private static float ax, ay, az, bx, by, bz, nx, ny, nz, ox, oy, oz;

    private static float lerp(float t, float a, float b) {
        return a + (b - a) * t;
    }

    private static float cos(float a) {
        return (float) Math.cos(a);
    }

    private static float sin(float a) {
        return (float) Math.sin(a);
    }

    /**
     * Sets up the plane for one side ({@code s} = +1 the player's left, -1 the right): swept back by {@code sweep}, the
     * bottom leaning off the back by {@code tilt}, the shoulder at (s * rootX, rootY, rootZ).
     */
    private static void plane(int s, float sweep, float tilt, float rootX, float rootY, float rootZ) {
        float cs = cos(sweep), ss = sin(sweep), ct = cos(tilt), st = sin(tilt);
        ax = s * cs;
        ay = 0.0F;
        az = ss;
        bx = s * st * ss;
        by = -ct;
        bz = -st * cs;
        nx = -s * ct * ss;
        ny = -st;
        nz = ct * cs;
        ox = s * rootX;
        oy = rootY;
        oz = rootZ;
    }

    private static float px(float a, float b, float c) {
        return ox + a * ax + b * bx + c * nx;
    }

    private static float py(float a, float b, float c) {
        return oy + a * ay + b * by + c * ny;
    }

    private static float pz(float a, float b, float c) {
        return oz + a * az + b * bz + c * nz;
    }

    // =================================================================================================================

    /** Draws both wings for {@code pass} (nothing when the wings draw in another). {@code far} drops the back faces. */
    static void draw(Mesh m, Cosmetic wings, WingPose p, boolean far, CosmeticPass pass) {
        if (pass != pass(wings)) {
            return;
        }
        // feathers and membranes are lit a little as if from above (see Mesh.lift); bones keep their own normals
        float lift = m.lift;
        m.lift = WING_LIFT;
        switch (wings.model()) {
            case "dragon" -> {
                for (int s = -1; s <= 1; s += 2) {
                    membraneWing(m, wings, p, s, far);
                }
            }
            case "butterfly" -> butterfly(m, wings, p, far);
            default -> {
                Style style = Style.of(wings.model());
                for (int s = -1; s <= 1; s += 2) {
                    birdWing(m, wings, style, p, s, far);
                }
            }
        }
        m.lift = lift;
    }

    static final float WING_LIFT = 0.45F;

    // =================================================================================================================
    // Bird wings

    private enum Style {
        FEATHER(CosmeticAtlas.PRIMARY, CosmeticAtlas.SECONDARY, CosmeticAtlas.COVERTS, CosmeticAtlas.MARGINALS, 0.40F, 1.0F, 1.0F, false, true),
        LEAF(CosmeticAtlas.LEAF, CosmeticAtlas.LEAF, CosmeticAtlas.LEAF_BAND, CosmeticAtlas.LEAF_BAND, 0.5F, 0.97F, 1.35F, false, true),
        EMBER(CosmeticAtlas.FLAME, CosmeticAtlas.FLAME, CosmeticAtlas.FLAME_BAND, CosmeticAtlas.FLAME_BAND, 0.46F, 1.0F, 1.1F, false, false),
        FROST(CosmeticAtlas.ICE, CosmeticAtlas.ICE, CosmeticAtlas.ICE_BAND, CosmeticAtlas.ICE_BAND, 0.5F, 1.02F, 1.05F, true, false);

        final CosmeticAtlas.Sprite primary;
        final CosmeticAtlas.Sprite secondary;
        final CosmeticAtlas.Sprite coverts;
        final CosmeticAtlas.Sprite marginals;
        /** Where the shaft sits across the blade sprite. */
        final float shaftU;
        final float length;
        final float width;
        /** A raised ridge along each blade (ice). */
        final boolean ridge;
        /** Grey sprites, coloured by the cosmetic; otherwise the sprite's own colours. */
        final boolean tinted;

        Style(CosmeticAtlas.Sprite primary, CosmeticAtlas.Sprite secondary, CosmeticAtlas.Sprite coverts, CosmeticAtlas.Sprite marginals,
              float shaftU, float length, float width, boolean ridge, boolean tinted) {
            this.primary = primary;
            this.secondary = secondary;
            this.coverts = coverts;
            this.marginals = marginals;
            this.shaftU = shaftU;
            this.length = length;
            this.width = width;
            this.ridge = ridge;
            this.tinted = tinted;
        }

        static Style of(String model) {
            return switch (model) {
                case "leaf" -> LEAF;
                case "ember" -> EMBER;
                case "frost" -> FROST;
                default -> FEATHER;
            };
        }
    }

    private static final float[] PRIMARY_LENGTH = {7.6F, 8.4F, 9.1F, 9.6F, 9.9F, 9.7F, 9.0F};
    private static final int PRIMARIES = 7;
    private static final int SECONDARIES = 6;

    /** Skeleton points in the plane: shoulder (0, 0), elbow, wrist, tip; and the bones' angles. */
    private static float ea, eb, wa, wb, ta, tb, a1, a2, a3;
    /** The band nodes along the arm and the directions their feathers point. */
    private static final float[] NODE_A = new float[4];
    private static final float[] NODE_B = new float[4];
    private static final float[] NODE_DIR = new float[4];
    private static final float[] NODE_W = new float[4];

    private static void birdWing(Mesh m, Cosmetic wings, Style style, WingPose p, int s, boolean far) {
        float sp = p.spread;
        float k = style.length;
        plane(s, lerp(sp, 0.13F, 0.40F) + 0.12F * p.sweep, lerp(sp, 0.16F, 0.03F) + p.lift + 0.10F * p.sweep - 0.08F * p.tuck,
                lerp(sp, 1.5F, 1.7F) - 0.25F * p.tuck, 2.0F + 0.6F * p.tuck, p.rootZ);
        // folded wings overlap at the spine: the right one rides on the left
        float side = s < 0 ? 0.55F * (1.0F - sp) : 0.0F;

        float l1 = 3.6F * k, l2 = 6.2F * k, l3 = 5.0F * k;
        a1 = lerp(sp, 0.95F, 0.36F) + p.flap - 0.3F * p.tuck * (1.0F - sp) - 0.15F * p.sweep * (1.0F - sp);
        a2 = lerp(sp, -1.62F, 0.15F) + 0.8F * p.flap - p.lag;
        a3 = lerp(sp, -1.75F, -0.12F) + 0.55F * p.flap - 1.5F * p.lag;
        ea = l1 * cos(a1);
        eb = l1 * sin(a1);
        wa = ea + l2 * cos(a2);
        wb = eb + l2 * sin(a2);
        ta = wa + l3 * cos(a3);
        tb = wb + l3 * sin(a3);

        int light = wings.light(), dark = wings.dark(), accent = wings.accent();
        float reach = 15.0F * k;
        boolean ember = style == Style.EMBER;

        // Primaries, from the outermost (lowest layer) in.
        for (int i = PRIMARIES - 1; i >= 0; i--) {
            float f = i / (float) (PRIMARIES - 1);
            float rel = lerp(sp, -0.05F - 0.025F * (PRIMARIES - 1 - i), lerp(f, -1.36F, -0.15F));
            float len = PRIMARY_LENGTH[i] * k * lerp(sp, 0.78F, 1.0F);
            float jitter = 0.0F;
            if (style == Style.LEAF) {
                jitter = (CosmeticAtlas.hash(i, 3) - 0.5F) * 0.16F;
                len *= 0.9F + 0.16F * CosmeticAtlas.hash(i, 5);
            } else if (ember) {
                len *= 1.0F + 0.05F * sin(p.time * 9.0F + i * 1.7F);
                jitter = 0.03F * sin(p.time * 6.0F + i);
            }
            float baseA = wa + (ta - wa) * f, baseB = wb + (tb - wb) * f;
            float angle = a3 + rel + jitter;
            float c = 0.06F * (PRIMARIES - 1 - i) + side;
            int root = tint(style, light, dark, dist(baseA, baseB) / reach);
            int tip = tint(style, light, dark, (dist(baseA, baseB) + len) / reach);
            blade(m, style.primary, style.shaftU, baseA, baseB, c, angle, len, 2.5F * style.width, 0.28F * f * sp, 0.10F * sp, root, tip, style.ridge, far);
        }
        // Secondaries, outer first (the inner ones lie on top).
        for (int j = SECONDARIES - 1; j >= 0; j--) {
            float f = 0.12F + 0.88F * j / (SECONDARIES - 1);
            float rel = lerp(sp, -0.05F, -1.62F + 0.06F * j);
            float len = (6.3F + 0.22F * j) * k;
            float jitter = 0.0F;
            if (style == Style.LEAF) {
                jitter = (CosmeticAtlas.hash(j, 13) - 0.5F) * 0.18F;
                len *= 0.88F + 0.18F * CosmeticAtlas.hash(j, 17);
            } else if (ember) {
                len *= 1.0F + 0.05F * sin(p.time * 8.0F + j * 2.3F);
            }
            float baseA = ea + (wa - ea) * f, baseB = eb + (wb - eb) * f;
            float angle = a2 + rel + jitter;
            float c = 0.48F - 0.025F * j + side;
            int root = tint(style, light, dark, dist(baseA, baseB) / reach);
            int tip = tint(style, light, dark, (dist(baseA, baseB) + len) / reach);
            blade(m, style.secondary, style.shaftU, baseA, baseB, c, angle, len, 3.0F * style.width, 0.0F, 0.05F * sp, root, tip, style.ridge, far);
        }
        // Tertials on the upper arm.
        for (int t = 0; t < 2; t++) {
            float f = t == 0 ? 0.35F : 0.8F;
            float rel = lerp(sp, t == 0 ? -2.95F : -2.92F, t == 0 ? -1.98F : -1.84F);
            float len = (t == 0 ? 5.4F : 5.9F) * k;
            float baseA = ea * f, baseB = eb * f;
            float angle = a1 + rel;
            int root = tint(style, light, dark, dist(baseA, baseB) / reach);
            int tip = tint(style, light, dark, (dist(baseA, baseB) + len) / reach);
            blade(m, style.secondary, style.shaftU, baseA, baseB, 0.66F + side, angle, len, 3.0F * style.width, 0.0F, 0.05F * sp, root, tip, style.ridge, far);
        }

        // Covert bands over the roots: nodes at the shoulder, elbow, wrist and a little way down the hand.
        float sec0 = a2 + lerp(sp, -0.05F, -1.62F);
        float sec5 = a2 + lerp(sp, -0.05F, -1.32F);
        float pri0 = a3 + lerp(sp, -0.2F, -1.36F);
        float pri3 = a3 + lerp(sp, -0.12F, lerp(0.5F, -1.36F, -0.15F));
        float ter = a1 + lerp(sp, -2.95F, -1.98F);
        int bandLight = style.tinted ? tint(style, light, accent, 0.0F) : 0xFFFFFFFF;
        int bandDark = style.tinted ? tint(style, light, dark, 0.45F) : 0xFFFFFFFF;

        node(0, 0.0F, 0.0F, ter, 2.6F * k);
        node(1, ea, eb, sec0, 3.3F * k);
        node(2, wa, wb, avgAngle(sec5, pri0), 3.3F * k);
        node(3, wa + (ta - wa) * 0.5F, wb + (tb - wb) * 0.5F, pri3, 2.5F * k);
        band(m, style.coverts, 0.86F + side, 0.0F, bandLight, bandDark, 0, far, false);

        node(0, 0.0F, 0.0F, ter, 1.5F * k);
        node(1, ea, eb, sec0, 1.9F * k);
        node(2, wa, wb, avgAngle(sec5, pri0), 1.8F * k);
        node(3, wa + (ta - wa) * 0.32F, wb + (tb - wb) * 0.32F, pri3, 1.2F * k);
        int leading = style == Style.LEAF ? wings.accent() : bandLight;
        // the rounded front edge takes the wing's own colour where the sprite brings its own (flame, ice)
        int edge = style.tinted ? leading : light;
        band(m, style.marginals, 1.06F + side, -0.2F, leading, bandLight, edge, far, true);
    }

    private static float dist(float a, float b) {
        return (float) Math.sqrt(a * a + b * b);
    }

    private static float avgAngle(float x, float y) {
        return (float) Math.atan2(sin(x) + sin(y), cos(x) + cos(y));
    }

    private static int tint(Style style, int light, int dark, float t) {
        return style.tinted ? CosmeticAtlas.mix(light, dark, CosmeticAtlas.smooth(0.0F, 1.0F, t)) : 0xFFFFFFFF;
    }

    private static void node(int i, float a, float b, float dir, float width) {
        NODE_A[i] = a;
        NODE_B[i] = b;
        NODE_DIR[i] = dir;
        NODE_W[i] = width;
    }

    /**
     * One feather (leaf, flame, shard) from (a, b) in the plane at layer depth {@code c}: a textured blade pointing at
     * {@code angle}, {@code twist} turning its leading vane up off the plane. One surface, wound to face away from the
     * back: Minecraft's entity shaders light each side of a face by its own side of the normal. Two segments along its
     * length, the tip half drooping by {@code droop} so the wing's surface curves; with {@code ridge} each segment is two
     * facets meeting at a raised shaft (ice). {@code far} draws it as one flat quad.
     */
    private static void blade(Mesh m, CosmeticAtlas.Sprite sp, float shaftU, float a, float b, float c, float angle, float len, float width,
                              float twist, float droop, int root, int tip, boolean ridge, boolean far) {
        float da = cos(angle), db = sin(angle);
        // direction along the blade, and its leading side (the direction turned a quarter towards the tip of the wing)
        float dx = da * ax + db * bx, dy = da * ay + db * by, dz = da * az + db * bz;
        float la = -db, lb = da;
        float wx = la * ax + lb * bx, wy = la * ay + lb * by, wz = la * az + lb * bz;
        float ct = cos(twist), st = sin(twist);
        wx = wx * ct + nx * st;
        wy = wy * ct + ny * st;
        wz = wz * ct + nz * st;
        // the blade's own normal, w x d, made to face away from the back; the corners below, in their order, wind
        // round d x w, so they are kept as they are when w x d had to be turned round and reversed when it did not
        float fx = wy * dz - wz * dy, fy = wz * dx - wx * dz, fz = wx * dy - wy * dx;
        float flen = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
        if (flen < 1.0E-5F) {
            return;
        }
        fx /= flen;
        fy /= flen;
        fz /= flen;
        boolean flip = fx * nx + fy * ny + fz * nz < 0.0F;
        if (flip) {
            fx = -fx;
            fy = -fy;
            fz = -fz;
        }
        float bx0 = px(a, b, c), by0 = py(a, b, c), bz0 = pz(a, b, c);
        float lead = shaftU * width, trail = (1.0F - shaftU) * width;
        float u0 = sp.u0(), u1 = sp.u1(), us = sp.u(shaftU);
        int segments = far ? 1 : 2;
        // the mid point bends down (towards the back) by the droop
        for (int g = 0; g < segments; g++) {
            float f0 = g / (float) segments, f1 = (g + 1) / (float) segments;
            float h0 = -droop * f0 * f0 * len, h1 = -droop * f1 * f1 * len;
            float cx0 = bx0 + dx * len * f0 + fx * h0, cy0 = by0 + dy * len * f0 + fy * h0, cz0 = bz0 + dz * len * f0 + fz * h0;
            float cx1 = bx0 + dx * len * f1 + fx * h1, cy1 = by0 + dy * len * f1 + fy * h1, cz1 = bz0 + dz * len * f1 + fz * h1;
            int k0 = CosmeticAtlas.mix(root, tip, f0), k1 = CosmeticAtlas.mix(root, tip, f1);
            float v0 = sp.v(f0), v1 = sp.v(f1);
            if (ridge && !far) {
                float r0 = 0.32F * (1.0F - 0.8F * f0), r1 = 0.32F * (1.0F - 0.8F * f1);
                facet(m, flip,
                        cx0 + wx * lead, cy0 + wy * lead, cz0 + wz * lead, k0, u0, v0,
                        cx0 + fx * r0, cy0 + fy * r0, cz0 + fz * r0, k0, us, v0,
                        cx1 + fx * r1, cy1 + fy * r1, cz1 + fz * r1, k1, us, v1,
                        cx1 + wx * lead, cy1 + wy * lead, cz1 + wz * lead, k1, u0, v1);
                facet(m, flip,
                        cx0 + fx * r0, cy0 + fy * r0, cz0 + fz * r0, k0, us, v0,
                        cx0 - wx * trail, cy0 - wy * trail, cz0 - wz * trail, k0, u1, v0,
                        cx1 - wx * trail, cy1 - wy * trail, cz1 - wz * trail, k1, u1, v1,
                        cx1 + fx * r1, cy1 + fy * r1, cz1 + fz * r1, k1, us, v1);
            } else {
                facet(m, flip,
                        cx0 + wx * lead, cy0 + wy * lead, cz0 + wz * lead, k0, u0, v0,
                        cx0 - wx * trail, cy0 - wy * trail, cz0 - wz * trail, k0, u1, v0,
                        cx1 - wx * trail, cy1 - wy * trail, cz1 - wz * trail, k1, u1, v1,
                        cx1 + wx * lead, cy1 + wy * lead, cz1 + wz * lead, k1, u0, v1);
            }
        }
    }

    /** A quad given leading-base, trailing-base, trailing-tip, leading-tip; {@code forward} keeps that order, else reverses it. */
    private static void facet(Mesh m, boolean forward,
                              float x0, float y0, float z0, int c0, float u0, float v0,
                              float x1, float y1, float z1, int c1, float u1, float v1,
                              float x2, float y2, float z2, int c2, float u2, float v2,
                              float x3, float y3, float z3, int c3, float u3, float v3) {
        if (forward) {
            m.flat(x0, y0, z0, c0, u0, v0, x1, y1, z1, c1, u1, v1, x2, y2, z2, c2, u2, v2, x3, y3, z3, c3, u3, v3);
        } else {
            m.flat(x3, y3, z3, c3, u3, v3, x2, y2, z2, c2, u2, v2, x1, y1, z1, c1, u1, v1, x0, y0, z0, c0, u0, v0);
        }
    }

    /**
     * A band of small feathers over the four nodes: the leading edge along the arm (pulled {@code lead} ahead of it), the
     * scalloped edge out along each node's feather direction. With {@code thick}, the band's underside sits lower and an
     * edge strip joins the two along the front, so the leading edge has body.
     */
    private static void band(Mesh m, CosmeticAtlas.Sprite sp, float c, float lead, int front, int back, int edge, boolean far, boolean thick) {
        float total = 0.0F;
        for (int i = 1; i < 4; i++) {
            total += dist(NODE_A[i] - NODE_A[i - 1], NODE_B[i] - NODE_B[i - 1]);
        }
        if (total < 1.0E-3F) {
            return;
        }
        float under = thick ? c + 1.2F : 0.12F;
        float along = 0.0F;
        for (int i = 0; i < 3; i++) {
            float seg = dist(NODE_A[i + 1] - NODE_A[i], NODE_B[i + 1] - NODE_B[i]);
            float uA = sp.u(along / total), uB = sp.u((along + seg) / total);
            along += seg;
            // leading points (a hair ahead of the arm, against the feather direction) and trailing points
            float d0 = NODE_DIR[i], d1 = NODE_DIR[i + 1];
            float la0 = NODE_A[i] - cos(d0) * lead, lb0 = NODE_B[i] - sin(d0) * lead;
            float la1 = NODE_A[i + 1] - cos(d1) * lead, lb1 = NODE_B[i + 1] - sin(d1) * lead;
            float ta0 = NODE_A[i] + cos(d0) * NODE_W[i], tb0 = NODE_B[i] + sin(d0) * NODE_W[i];
            float ta1 = NODE_A[i + 1] + cos(d1) * NODE_W[i + 1], tb1 = NODE_B[i + 1] + sin(d1) * NODE_W[i + 1];
            // top face (the band's own normal faces away from the back when wound this way for s = +1; facet() sorts it)
            quadUp(m, true, la0, lb0, c, uA, sp.v0(), la1, lb1, c, uB, sp.v0(), ta1, tb1, c, uB, sp.v1(), ta0, tb0, c, uA, sp.v1(), front, back);
            if (!far) {
                quadUp(m, false, la0, lb0, c - under, uA, sp.v0(), la1, lb1, c - under, uB, sp.v0(), ta1, tb1, c - under * 0.3F, uB, sp.v1(),
                        ta0, tb0, c - under * 0.3F, uA, sp.v1(), CosmeticAtlas.scale(front, 0.88F), CosmeticAtlas.scale(back, 0.88F));
                if (thick) {
                    // the rounded front: a strip from the top face down to the underside along the leading edge
                    quadUp(m, true, la0, lb0, c, CosmeticAtlas.WHITE_U, CosmeticAtlas.WHITE_V, la1, lb1, c, CosmeticAtlas.WHITE_U, CosmeticAtlas.WHITE_V,
                            la1, lb1, c - under, CosmeticAtlas.WHITE_U, CosmeticAtlas.WHITE_V, la0, lb0, c - under, CosmeticAtlas.WHITE_U,
                            CosmeticAtlas.WHITE_V, CosmeticAtlas.scale(edge, 0.97F), CosmeticAtlas.scale(edge, 0.92F));
                }
            }
        }
    }

    /**
     * A quad from four plane points (a, b, c), wound so its normal points away from the back ({@code up}) or towards it.
     * {@code front} colours the first two corners, {@code back} the last two.
     */
    private static void quadUp(Mesh m, boolean up, float a0, float b0, float c0, float u0, float v0, float a1, float b1, float c1, float u1,
                               float v1, float a2, float b2, float c2, float u2, float v2, float a3, float b3, float c3, float u3, float v3,
                               int front, int back) {
        float x0 = px(a0, b0, c0), y0 = py(a0, b0, c0), z0 = pz(a0, b0, c0);
        float x1 = px(a1, b1, c1), y1 = py(a1, b1, c1), z1 = pz(a1, b1, c1);
        float x2 = px(a2, b2, c2), y2 = py(a2, b2, c2), z2 = pz(a2, b2, c2);
        float x3 = px(a3, b3, c3), y3 = py(a3, b3, c3), z3 = pz(a3, b3, c3);
        // which way does this winding face?
        float ex = x2 - x0, ey = y2 - y0, ez = z2 - z0, gx = x3 - x1, gy = y3 - y1, gz = z3 - z1;
        float cx = ey * gz - ez * gy, cy = ez * gx - ex * gz, cz = ex * gy - ey * gx;
        boolean faces = cx * nx + cy * ny + cz * nz > 0.0F;
        facet(m, faces == up, x0, y0, z0, front, u0, v0, x1, y1, z1, front, u1, v1, x2, y2, z2, back, u2, v2, x3, y3, z3, back, u3, v3);
    }

    // =================================================================================================================
    // Dragon: bone and membrane

    private static final float[] FINGER_FOLD = {-1.40F, -1.62F, -1.85F};
    private static final float[] FINGER_OPEN = {0.12F, -0.42F, -0.92F};
    private static final float[] FINGER_LEN = {10.6F, 9.6F, 8.2F};
    private static final float[] FA = new float[3];
    private static final float[] FB = new float[3];

    private static void membraneWing(Mesh m, Cosmetic wings, WingPose p, int s, boolean far) {
        float sp = p.spread;
        plane(s, lerp(sp, 0.12F, 0.36F) + 0.12F * p.sweep, lerp(sp, 0.15F, 0.04F) + p.lift + 0.1F * p.sweep - 0.08F * p.tuck,
                lerp(sp, 1.4F, 1.6F) - 0.25F * p.tuck, 2.2F + 0.6F * p.tuck, p.rootZ);
        float side = s < 0 ? 0.6F * (1.0F - sp) : 0.0F;
        float l1 = 3.8F, l2 = 5.6F;
        a1 = lerp(sp, 1.0F, 0.42F) + p.flap - 0.3F * p.tuck * (1.0F - sp);
        a2 = lerp(sp, -1.6F, 0.20F) + 0.75F * p.flap - p.lag;
        ea = l1 * cos(a1);
        eb = l1 * sin(a1);
        wa = ea + l2 * cos(a2);
        wb = eb + l2 * sin(a2);
        for (int i = 0; i < 3; i++) {
            float angle = lerp(sp, FINGER_FOLD[i], FINGER_OPEN[i]) + 0.5F * p.flap - 1.3F * p.lag;
            FA[i] = wa + FINGER_LEN[i] * cos(angle);
            FB[i] = wb + FINGER_LEN[i] * sin(angle);
        }
        // where the membrane meets the body, by the waist
        float ka = lerp(sp, 0.35F, 0.55F), kb = -8.6F;

        int light = wings.light(), dark = wings.dark(), bone = wings.accent();
        float billow = 0.9F * sp;
        float reach = 16.0F;
        // panels between the fingers, then down to the waist (scalloped), then the inner panels against the arm
        panel(m, CosmeticAtlas.MEMBRANE, wa, wb, FA[0], FB[0], FA[1], FB[1], side, billow, light, dark, reach, far);
        panel(m, CosmeticAtlas.MEMBRANE, wa, wb, FA[1], FB[1], FA[2], FB[2], side, billow, light, dark, reach, far);
        panel(m, CosmeticAtlas.MEMBRANE, wa, wb, FA[2], FB[2], ka, kb, side, billow * 0.8F, light, dark, reach, far);
        panel(m, CosmeticAtlas.MEMBRANE_INNER, ea, eb, wa, wb, ka, kb, side, billow * 0.4F, light, dark, reach, far);
        panel(m, CosmeticAtlas.MEMBRANE_INNER, 0.0F, 0.0F, ea, eb, ka, kb, side, 0.0F, light, dark, reach, far);

        // bones over the membrane
        float c = side + 0.25F;
        boneSeg(m, 0.0F, 0.0F, c, ea, eb, c, 0.62F, 0.5F, bone);
        boneSeg(m, ea, eb, c, wa, wb, c, 0.5F, 0.4F, bone);
        for (int i = 0; i < 3; i++) {
            boneSeg(m, wa, wb, c, FA[i], FB[i], c + 0.1F * sp, 0.34F - 0.04F * i, 0.07F, bone);
        }
        // the claw at the wrist, pointing forward and up
        float claw = a2 + lerp(sp, 2.75F, 1.15F);
        boneSeg(m, wa, wb, c, wa + 1.8F * cos(claw), wb + 1.8F * sin(claw), c, 0.3F, 0.02F, 0xFFE9E1D2);
    }

    /**
     * A membrane triangle: apex (a0, b0) and the far edge (a1, b1) to (a2, b2), which the sprite scallops. Split at its
     * middle, pushed off the plane by {@code billow}, so an open wing cups; both faces.
     */
    private static void panel(Mesh m, CosmeticAtlas.Sprite sp, float a0, float b0, float a1, float b1, float a2, float b2, float c, float billow,
                              int light, int dark, float reach, boolean far) {
        float ga = (a0 + a1 + a2) / 3.0F, gb = (b0 + b1 + b2) / 3.0F, gc = c + billow;
        float u0 = sp.u0(), u1 = sp.u1();
        float va = sp.v(0.5F), vb = sp.v0(), vc = sp.v1();
        // the centre's UV is the average of the corners'
        float gu = (u0 + u1 + u1) / 3.0F, gv = (va + vb + vc) / 3.0F;
        int c0 = CosmeticAtlas.mix(light, dark, dist(a0, b0) / reach);
        int c1 = CosmeticAtlas.mix(light, dark, dist(a1, b1) / reach);
        int c2 = CosmeticAtlas.mix(light, dark, dist(a2, b2) / reach);
        int cg = CosmeticAtlas.mix(light, dark, dist(ga, gb) / reach);
        for (int face = 1; face >= (far ? 1 : -1); face -= 2) {
            float o = face * 0.05F;
            boolean up = face > 0;
            int k0 = up ? c0 : CosmeticAtlas.scale(c0, 0.85F), k1 = up ? c1 : CosmeticAtlas.scale(c1, 0.85F);
            int k2 = up ? c2 : CosmeticAtlas.scale(c2, 0.85F), kg = up ? cg : CosmeticAtlas.scale(cg, 0.85F);
            triUp(m, up, a0, b0, c + o, k0, u0, va, a1, b1, c + o, k1, u1, vb, ga, gb, gc + o, kg, gu, gv);
            triUp(m, up, a1, b1, c + o, k1, u1, vb, a2, b2, c + o, k2, u1, vc, ga, gb, gc + o, kg, gu, gv);
            triUp(m, up, a2, b2, c + o, k2, u1, vc, a0, b0, c + o, k0, u0, va, ga, gb, gc + o, kg, gu, gv);
        }
    }

    private static void triUp(Mesh m, boolean up, float a0, float b0, float c0, int k0, float u0, float v0, float a1, float b1, float c1, int k1,
                              float u1, float v1, float a2, float b2, float c2, int k2, float u2, float v2) {
        float x0 = px(a0, b0, c0), y0 = py(a0, b0, c0), z0 = pz(a0, b0, c0);
        float x1 = px(a1, b1, c1), y1 = py(a1, b1, c1), z1 = pz(a1, b1, c1);
        float x2 = px(a2, b2, c2), y2 = py(a2, b2, c2), z2 = pz(a2, b2, c2);
        float ex = x1 - x0, ey = y1 - y0, ez = z1 - z0, gx = x2 - x0, gy = y2 - y0, gz = z2 - z0;
        float cx = ey * gz - ez * gy, cy = ez * gx - ex * gz, cz = ex * gy - ey * gx;
        boolean faces = cx * nx + cy * ny + cz * nz > 0.0F;
        if (faces == up) {
            m.flat(x0, y0, z0, k0, u0, v0, x1, y1, z1, k1, u1, v1, x2, y2, z2, k2, u2, v2, x2, y2, z2, k2, u2, v2);
        } else {
            m.flat(x0, y0, z0, k0, u0, v0, x2, y2, z2, k2, u2, v2, x1, y1, z1, k1, u1, v1, x1, y1, z1, k1, u1, v1);
        }
    }

    /** A tapered bone of three faces from one plane point to another, with smooth normals. */
    private static void boneSeg(Mesh m, float a0, float b0, float c0, float a1, float b1, float c1, float r0, float r1, int color) {
        float x0 = px(a0, b0, c0), y0 = py(a0, b0, c0), z0 = pz(a0, b0, c0);
        float x1 = px(a1, b1, c1), y1 = py(a1, b1, c1), z1 = pz(a1, b1, c1);
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0E-4F) {
            return;
        }
        dx /= len;
        dy /= len;
        dz /= len;
        // e1: the plane normal made square to the bone; e2: across it
        float dot = nx * dx + ny * dy + nz * dz;
        float e1x = nx - dot * dx, e1y = ny - dot * dy, e1z = nz - dot * dz;
        float e1l = (float) Math.sqrt(e1x * e1x + e1y * e1y + e1z * e1z);
        e1x /= e1l;
        e1y /= e1l;
        e1z /= e1l;
        float e2x = dy * e1z - dz * e1y, e2y = dz * e1x - dx * e1z, e2z = dx * e1y - dy * e1x;
        float u = CosmeticAtlas.WHITE_U, v = CosmeticAtlas.WHITE_V;
        int lit = CosmeticAtlas.scale(color, 1.25F);
        for (int i = 0; i < 3; i++) {
            float t0 = (float) (Math.PI / 2 + i * Math.PI * 2 / 3), t1 = (float) (Math.PI / 2 + (i + 1) * Math.PI * 2 / 3);
            float n0x = cos(t0) * e2x + sin(t0) * e1x, n0y = cos(t0) * e2y + sin(t0) * e1y, n0z = cos(t0) * e2z + sin(t0) * e1z;
            float n1x = cos(t1) * e2x + sin(t1) * e1x, n1y = cos(t1) * e2y + sin(t1) * e1y, n1z = cos(t1) * e2z + sin(t1) * e1z;
            int col0 = i == 0 ? lit : color;
            m.vertex(x1 + n0x * r1, y1 + n0y * r1, z1 + n0z * r1, col0, u, v, n0x, n0y, n0z);
            m.vertex(x1 + n1x * r1, y1 + n1y * r1, z1 + n1z * r1, color, u, v, n1x, n1y, n1z);
            m.vertex(x0 + n1x * r0, y0 + n1y * r0, z0 + n1z * r0, color, u, v, n1x, n1y, n1z);
            m.vertex(x0 + n0x * r0, y0 + n0y * r0, z0 + n0z * r0, col0, u, v, n0x, n0y, n0z);
        }
    }

    // =================================================================================================================
    // Butterfly

    private static void butterfly(Mesh m, Cosmetic wings, WingPose p, boolean far) {
        float sp = p.spread;
        // basking on the ground, a quick flutter in the air
        float bask = 0.22F * (0.5F + 0.5F * sin(p.time * 1.4F)) * (1.0F - sp);
        float flutter = 0.42F * (0.5F + 0.5F * sin(p.time * 15.0F)) * sp;
        float open = lerp(sp, 0.95F, 0.18F) + bask + flutter - 0.6F * p.flap + 0.35F * p.sweep + 0.2F * p.tuck;
        for (int s = -1; s <= 1; s += 2) {
            // the hinge runs down the spine; "open" turns each wing back about it
            plane(s, open, 0.12F + 0.1F * (1.0F - sp), 0.55F, 3.2F + 0.5F * p.tuck, p.rootZ + 0.3F);
            wingPanel(m, CosmeticAtlas.FOREWING, 0.0F, 12.6F, 8.4F, -0.9F, 0.0F, 0.55F, far);
            plane(s, open + 0.08F, 0.16F + 0.1F * (1.0F - sp), 0.55F, 3.2F + 0.5F * p.tuck, p.rootZ + 0.3F);
            wingPanel(m, CosmeticAtlas.HINDWING, 0.0F, 9.6F, 0.6F, -8.6F, 0.15F, 0.45F, far);
        }
        // the body between them
        int ink = wings.accent();
        float z = p.rootZ + 0.35F;
        m.box(-0.55F, 1.6F + 0.5F * p.tuck, z, 0.55F, 9.0F + 0.5F * p.tuck, z + 1.0F, CosmeticAtlas.scale(ink, 1.4F), ink);
    }

    /**
     * A butterfly wing over the plane rectangle a0..a1 by b0 (sprite top) .. b1 (sprite bottom), as a 2 x 2 grid whose
     * middle is pushed off the plane by {@code cup}, so it reads as a thin, slightly curved sheet.
     */
    private static void wingPanel(Mesh m, CosmeticAtlas.Sprite sp, float a0, float a1, float b0, float b1, float c, float cup, boolean far) {
        for (int face = 1; face >= (far ? 1 : -1); face -= 2) {
            float o = face * 0.05F;
            int tint = face > 0 ? 0xFFFFFFFF : 0xFFE4E4E4;
            for (int i = 0; i < 2; i++) {
                for (int j = 0; j < 2; j++) {
                    float fa0 = i * 0.5F, fa1 = fa0 + 0.5F, fb0 = j * 0.5F, fb1 = fb0 + 0.5F;
                    float qa0 = a0 + (a1 - a0) * fa0, qa1 = a0 + (a1 - a0) * fa1;
                    float qb0 = b0 + (b1 - b0) * fb0, qb1 = b0 + (b1 - b0) * fb1;
                    quadUp(m, face > 0,
                            qa0, qb0, c + o + cupAt(fa0, fb0, cup), sp.u(fa0), sp.v(fb0),
                            qa1, qb0, c + o + cupAt(fa1, fb0, cup), sp.u(fa1), sp.v(fb0),
                            qa1, qb1, c + o + cupAt(fa1, fb1, cup), sp.u(fa1), sp.v(fb1),
                            qa0, qb1, c + o + cupAt(fa0, fb1, cup), sp.u(fa0), sp.v(fb1), tint, tint);
                }
            }
        }
    }

    private static float cupAt(float fa, float fb, float cup) {
        float ea = 1.0F - Math.abs(fa - 0.5F) * 2.0F, eb = 1.0F - Math.abs(fb - 0.5F) * 2.0F;
        return cup * ea * eb + 0.25F * cup * fa;
    }
}
