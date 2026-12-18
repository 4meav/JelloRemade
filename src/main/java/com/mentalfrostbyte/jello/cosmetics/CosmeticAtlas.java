package com.mentalfrostbyte.jello.cosmetics;

/**
 * The one texture every Jello cosmetic model is drawn with, painted in code (no image files): a white corner for the
 * plain vertex-coloured shapes, and the sprites the wings are made of. Most sprites are grey, so a vertex colour tints
 * them into each cosmetic's colours; the flame, ice and butterfly sprites carry their own colours. One texture means
 * every opaque cosmetic part shares one render type, so a player's hat, halo and wings batch together.
 * <p>
 * Pure Java ({@link #pixels()} is ARGB, row by row, y down), so the thumbnail baker paints the same texture the game
 * uploads.
 */
final class CosmeticAtlas {
    static final int SIZE = 512;

    /** A rectangle of the atlas in texels, and its UVs. */
    record Sprite(int x, int y, int w, int h) {
        float u0() {
            return this.x / (float) SIZE;
        }

        float v0() {
            return this.y / (float) SIZE;
        }

        float u1() {
            return (this.x + this.w) / (float) SIZE;
        }

        float v1() {
            return (this.y + this.h) / (float) SIZE;
        }

        /** U at a fraction across. */
        float u(float f) {
            return (this.x + f * this.w) / SIZE;
        }

        /** V at a fraction down. */
        float v(float f) {
            return (this.y + f * this.h) / SIZE;
        }
    }

    static final Sprite WHITE = new Sprite(0, 0, 8, 8);
    static final float WHITE_U = 4.0F / SIZE;
    static final float WHITE_V = 4.0F / SIZE;

    // Feathers: the quill at the top (v = 0), the tip at the bottom; the leading vane on the left.
    static final Sprite PRIMARY = new Sprite(16, 0, 32, 128);
    static final Sprite SECONDARY = new Sprite(48, 0, 32, 112);
    // Bands of small feathers laid along the arm: u runs along the arm, v from the leading edge to the scalloped edge.
    static final Sprite COVERTS = new Sprite(80, 0, 128, 32);
    static final Sprite MARGINALS = new Sprite(80, 32, 128, 32);
    static final Sprite LEAF = new Sprite(208, 0, 48, 128);
    static final Sprite LEAF_BAND = new Sprite(80, 64, 128, 32);
    static final Sprite FLAME = new Sprite(256, 0, 32, 128);
    static final Sprite FLAME_BAND = new Sprite(80, 96, 128, 32);
    static final Sprite ICE = new Sprite(288, 0, 32, 128);
    static final Sprite ICE_BAND = new Sprite(80, 128, 128, 32);
    /** A membrane panel, mapped onto a triangle: apex (0, 0.5), edge corners (1, 0) and (1, 1); scalloped at u = 1. */
    static final Sprite MEMBRANE = new Sprite(320, 0, 128, 128);
    /** The same membrane without the scallop, for the panels against the body. */
    static final Sprite MEMBRANE_INNER = new Sprite(320, 128, 128, 128);
    /** Butterfly wings: u from the body (0) out, v from the front edge (0) back; the shape is in the sprite. */
    static final Sprite FOREWING = new Sprite(0, 256, 192, 128);
    static final Sprite HINDWING = new Sprite(192, 256, 160, 128);

    private static int[] pixels;

    private CosmeticAtlas() {
    }

    /** The atlas, painted on first use. */
    static synchronized int[] pixels() {
        if (pixels == null) {
            pixels = paint();
        }
        return pixels;
    }

    // =================================================================================================================

    private static int[] paint() {
        int[] px = new int[SIZE * SIZE];
        fill(px, WHITE, 0xFFFFFFFF);
        feather(px, PRIMARY, true);
        feather(px, SECONDARY, false);
        band(px, COVERTS, 5, 0.42F, 0.62F, 0x0);
        band(px, MARGINALS, 9, 0.30F, 0.70F, 0x1);
        leaf(px, LEAF);
        leafBand(px, LEAF_BAND);
        flame(px, FLAME);
        flameBand(px, FLAME_BAND);
        ice(px, ICE);
        iceBand(px, ICE_BAND);
        membrane(px, MEMBRANE, true);
        membrane(px, MEMBRANE_INNER, false);
        Cosmetic butterfly = Cosmetic.byId(CosmeticCategory.WINGS, "butterfly");
        int light = butterfly != null ? butterfly.light() : 0xFFFF9A5A;
        int dark = butterfly != null ? butterfly.dark() : 0xFF3D99F6;
        int ink = butterfly != null ? butterfly.accent() : 0xFF26262B;
        butterfly(px, FOREWING, true, light, dark, ink);
        butterfly(px, HINDWING, false, light, dark, ink);
        return px;
    }

    // ---- small helpers -----------------------------------------------------------------------------------------------

    private static void fill(int[] px, Sprite s, int color) {
        for (int y = s.y; y < s.y + s.h; y++) {
            for (int x = s.x; x < s.x + s.w; x++) {
                px[y * SIZE + x] = color;
            }
        }
    }

    private static void set(int[] px, Sprite s, int x, int y, int color) {
        px[(s.y + y) * SIZE + s.x + x] = color;
    }

    static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    static float smooth(float e0, float e1, float x) {
        float t = clamp((x - e0) / (e1 - e0), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    static int grey(float lum) {
        int g = Math.round(clamp(lum, 0.0F, 1.0F) * 255.0F);
        return 0xFF000000 | g << 16 | g << 8 | g;
    }

    static int mix(int a, int b, float t) {
        float k = clamp(t, 0.0F, 1.0F);
        int aa = a >>> 24, ar = a >> 16 & 0xFF, ag = a >> 8 & 0xFF, ab = a & 0xFF;
        int ba = b >>> 24, br = b >> 16 & 0xFF, bg = b >> 8 & 0xFF, bb = b & 0xFF;
        return Math.round(aa + (ba - aa) * k) << 24 | Math.round(ar + (br - ar) * k) << 16 | Math.round(ag + (bg - ag) * k) << 8
                | Math.round(ab + (bb - ab) * k);
    }

    static int scale(int color, float k) {
        int r = Math.round(clamp((color >> 16 & 0xFF) * k, 0, 255));
        int g = Math.round(clamp((color >> 8 & 0xFF) * k, 0, 255));
        int b = Math.round(clamp((color & 0xFF) * k, 0, 255));
        return color & 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** A stable pseudo-random number in 0..1 for an integer pair. */
    static float hash(int x, int y) {
        long h = x * 73856093L ^ y * 19349663L ^ 0x5DEECE66DL;
        h ^= h >>> 13;
        h *= 0x5bd1e995L;
        h ^= h >>> 15;
        return (h & 0xFFFF) / 65535.0F;
    }

    // ---- feathers ----------------------------------------------------------------------------------------------------

    /**
     * A flight feather pointing down the sprite. {@code primary}: long, narrow, the leading vane slim, a rounded point;
     * otherwise broad with a blunt, slightly notched end. Grey: the base is shaded (it lies under the coverts), the
     * shaft is light, the barbs run diagonally to the tip, and the vane edges darken.
     */
    private static void feather(int[] px, Sprite s, boolean primary) {
        int w = s.w, h = s.h;
        for (int y = 0; y < h; y++) {
            float t = (y + 0.5F) / h;
            // the shaft drifts a little towards the trailing vane
            float shaft = (primary ? 0.40F : 0.47F) + (primary ? 0.05F : 0.02F) * t;
            float body = smooth(0.0F, primary ? 0.22F : 0.16F, t);
            float tipT = primary ? smooth(0.62F, 1.0F, t) : smooth(0.80F, 1.0F, t);
            float round = primary ? (float) Math.sqrt(Math.max(0.0F, 1.0F - tipT * tipT)) : (float) Math.sqrt(Math.max(0.0F, 1.0F - tipT * tipT * tipT));
            float lead = (primary ? 0.24F : 0.40F) * body * round;
            float trail = (primary ? 0.52F : 0.50F) * body * round;
            for (int x = 0; x < w; x++) {
                float u = (x + 0.5F) / w;
                float d = u - shaft;
                float half = d < 0 ? lead : trail;
                float edge = half <= 1.0E-4F ? 2.0F : Math.abs(d) / half;
                boolean quill = t < 0.12F && Math.abs(d) * w < 1.2F;
                // a split or two in the trailing vane, as real feathers have
                boolean split = d > 0 && Math.abs(t - (primary ? 0.58F : 0.66F) - d * 0.55F) < 0.006F && edge > 0.55F;
                if ((edge > 1.0F || split) && !quill) {
                    set(px, s, x, y, 0);
                    continue;
                }
                float lum;
                if (Math.abs(d) * w < (primary ? 0.9F : 1.0F) * (1.2F - 0.6F * t) || quill) {
                    lum = 0.97F;
                } else {
                    // barbs: fine stripes angled down and out
                    float along = (t * h - Math.abs(d) * w * 0.9F) * 0.9F;
                    float barb = 0.5F + 0.5F * (float) Math.sin(along * 2.1F);
                    lum = 0.93F - 0.05F * barb * smooth(0.25F, 0.9F, edge) - 0.13F * smooth(0.72F, 1.0F, edge);
                    // the trailing vane is a touch darker than the leading one
                    lum -= d > 0 ? 0.03F : 0.0F;
                }
                // under the coverts, and a darker tip
                lum -= 0.22F * (1.0F - smooth(0.06F, primary ? 0.34F : 0.42F, t));
                lum -= 0.08F * smooth(0.82F, 1.0F, t);
                set(px, s, x, y, grey(lum));
            }
        }
    }

    /**
     * A band of overlapping small feathers: solid near the arm, then {@code lobes} rounded tips. Grey, with a shaft line in
     * each lobe and a soft shade where a lobe tucks under its neighbour.
     */
    private static void band(int[] px, Sprite s, int lobes, float solid, float depth, int style) {
        int w = s.w, h = s.h;
        for (int y = 0; y < h; y++) {
            float v = (y + 0.5F) / h;
            for (int x = 0; x < w; x++) {
                float u = (x + 0.5F) / w;
                float cell = u * lobes;
                int index = (int) cell;
                float f = cell - index - 0.5F;
                // the lobe's tip, a little longer in the middle of each lobe
                float tip = solid + depth * (float) Math.sqrt(Math.max(0.0F, 1.0F - 4.0F * f * f)) * (0.88F + 0.12F * hash(index, style));
                // a rounded leading edge for the marginal band
                boolean top = style == 1 && v < 0.12F && Math.abs(u - 0.5F) > 0.5F - 0.5F * (float) Math.sqrt(v / 0.12F);
                if (v > tip || top) {
                    set(px, s, x, y, 0);
                    continue;
                }
                float lum = 0.95F;
                lum -= 0.10F * smooth(0.25F, 0.5F, Math.abs(f)) * smooth(solid * 0.7F, tip, v);
                lum -= 0.06F * smooth(tip - 0.12F, tip, v);
                if (Math.abs(f) * w / lobes < 0.6F && v > solid * 0.6F) {
                    lum = Math.max(lum, 0.98F);
                }
                lum -= 0.05F * (1.0F - smooth(0.0F, 0.35F, v));
                set(px, s, x, y, grey(lum));
            }
        }
    }

    // ---- leaves ------------------------------------------------------------------------------------------------------

    private static void leaf(int[] px, Sprite s) {
        int w = s.w, h = s.h;
        for (int y = 0; y < h; y++) {
            float t = (y + 0.5F) / h;
            for (int x = 0; x < w; x++) {
                float u = (x + 0.5F) / w;
                float d = u - 0.5F;
                // stalk, then an ovate blade with a long point and small teeth
                float blade = t < 0.10F ? 0.0F : (float) Math.pow(Math.sin(Math.PI * (t - 0.10F) / 0.90F), 0.75) * (1.0F - 0.35F * t);
                float teeth = 0.035F * (0.5F + 0.5F * (float) Math.sin(t * h * 0.9F));
                float half = 0.47F * blade - teeth * blade;
                boolean stalk = t < 0.12F && Math.abs(d) * w < 1.3F;
                if (Math.abs(d) > half && !stalk) {
                    set(px, s, x, y, 0);
                    continue;
                }
                float lum = 0.86F + 0.08F * (d < 0 ? 1 : 0) - 0.12F * smooth(0.6F, 1.0F, Math.abs(d) / Math.max(half, 1.0E-3F));
                // midrib and veins running out towards the tip
                if (Math.abs(d) * w < 1.0F || stalk) {
                    lum = 1.0F;
                } else {
                    float vein = t * h - Math.abs(d) * w * 1.4F;
                    if (((vein % 9.0F) + 9.0F) % 9.0F < 1.0F && Math.abs(d) < half * 0.85F) {
                        lum += 0.09F;
                    }
                }
                lum -= 0.1F * smooth(0.75F, 1.0F, t);
                set(px, s, x, y, grey(lum));
            }
        }
    }

    private static void leafBand(int[] px, Sprite s) {
        int w = s.w, h = s.h;
        int leaves = 6;
        for (int y = 0; y < h; y++) {
            float v = (y + 0.5F) / h;
            for (int x = 0; x < w; x++) {
                float u = (x + 0.5F) / w;
                float cell = u * leaves;
                int index = (int) cell;
                float f = cell - index - 0.5F;
                // pointed leaves hanging off a vine along the top
                float len = 0.35F + 0.55F * (0.85F + 0.15F * hash(index, 7));
                float width = 0.5F * (float) Math.sin(Math.PI * clamp((v - 0.08F) / len, 0.0F, 1.0F));
                boolean vine = v < 0.16F;
                if (!vine && (v > 0.08F + len || Math.abs(f) > width)) {
                    set(px, s, x, y, 0);
                    continue;
                }
                float lum = vine ? 0.62F : 0.9F - 0.12F * smooth(0.5F, 1.0F, Math.abs(f) / Math.max(width, 1.0E-3F)) + (f < 0 ? 0.05F : 0.0F);
                if (!vine && Math.abs(f) * w / leaves < 0.7F) {
                    lum = 0.99F;
                }
                set(px, s, x, y, grey(lum));
            }
        }
    }

    // ---- flames (in colour) ------------------------------------------------------------------------------------------

    private static final int FLAME_CORE = 0xFFFFF4C2;
    private static final int FLAME_GOLD = 0xFFFFC23D;
    private static final int FLAME_ORANGE = 0xFFFF7A1F;
    private static final int FLAME_RED = 0xFFD8341E;
    private static final int FLAME_DEEP = 0xFF7A1A10;

    private static int flameColor(float heat) {
        if (heat > 0.8F) {
            return mix(FLAME_GOLD, FLAME_CORE, (heat - 0.8F) / 0.2F);
        }
        if (heat > 0.55F) {
            return mix(FLAME_ORANGE, FLAME_GOLD, (heat - 0.55F) / 0.25F);
        }
        if (heat > 0.25F) {
            return mix(FLAME_RED, FLAME_ORANGE, (heat - 0.25F) / 0.3F);
        }
        return mix(FLAME_DEEP, FLAME_RED, heat / 0.25F);
    }

    /** A feather of fire: a feather's outline whose end breaks into three tongues; hot (pale) along the shaft. */
    private static void flame(int[] px, Sprite s) {
        int w = s.w, h = s.h;
        for (int y = 0; y < h; y++) {
            float t = (y + 0.5F) / h;
            float body = smooth(0.0F, 0.2F, t) * (1.0F - 0.55F * smooth(0.5F, 1.0F, t));
            for (int x = 0; x < w; x++) {
                float u = (x + 0.5F) / w;
                float d = u - 0.46F;
                float half = 0.46F * body;
                // tongues: the outline waves more towards the end
                float wave = smooth(0.45F, 1.0F, t);
                float tongue = (float) Math.cos((d / Math.max(half, 1.0E-3F)) * Math.PI * 1.5F);
                float reach = 0.78F + 0.22F * tongue * wave + 0.03F * (float) Math.sin(t * 40.0F);
                boolean inside = Math.abs(d) <= half && t <= reach + 0.2F * (1.0F - wave);
                if (!inside || t > 0.99F) {
                    set(px, s, x, y, 0);
                    continue;
                }
                float edge = Math.abs(d) / Math.max(half, 1.0E-3F);
                float heat = (1.0F - edge) * (1.0F - 0.6F * t) + 0.25F * (1.0F - t);
                heat += 0.08F * (float) Math.sin((t * h - Math.abs(d) * w) * 0.8F);
                set(px, s, x, y, flameColor(clamp(heat, 0.0F, 1.0F)));
            }
        }
    }

    private static void flameBand(int[] px, Sprite s) {
        int w = s.w, h = s.h;
        int lobes = 7;
        for (int y = 0; y < h; y++) {
            float v = (y + 0.5F) / h;
            for (int x = 0; x < w; x++) {
                float u = (x + 0.5F) / w;
                float cell = u * lobes;
                int index = (int) cell;
                float f = cell - index - 0.5F;
                float tip = 0.45F + 0.5F * (float) Math.pow(Math.max(0.0F, 1.0F - 4.0F * f * f), 0.6) * (0.8F + 0.2F * hash(index, 3));
                if (v > tip) {
                    set(px, s, x, y, 0);
                    continue;
                }
                float heat = 0.95F - 0.8F * v / tip + 0.1F * (1.0F - Math.abs(f) * 2.0F);
                set(px, s, x, y, flameColor(clamp(heat, 0.0F, 1.0F)));
            }
        }
    }

    // ---- ice (in colour) ---------------------------------------------------------------------------------------------

    private static final int ICE_WHITE = 0xFFF4FBFF;
    private static final int ICE_PALE = 0xFFC9ECFF;
    private static final int ICE_BLUE = 0xFF7CC4F5;
    private static final int ICE_DEEP = 0xFF3F86D0;

    /** A shard of ice: a long blade with a ridge, a lit and a shaded facet, white rims and a few inner cracks. */
    private static void ice(int[] px, Sprite s) {
        int w = s.w, h = s.h;
        for (int y = 0; y < h; y++) {
            float t = (y + 0.5F) / h;
            // widest a third of the way down, straight sides to a sharp point
            float half = t < 0.32F ? 0.44F * smooth(0.0F, 0.32F, t) : 0.44F * (1.0F - (t - 0.32F) / 0.68F);
            float ridge = 0.5F;
            for (int x = 0; x < w; x++) {
                float u = (x + 0.5F) / w;
                float d = u - ridge;
                if (Math.abs(d) > half || half < 0.02F) {
                    set(px, s, x, y, 0);
                    continue;
                }
                float edge = Math.abs(d) / half;
                int color = d < 0 ? mix(ICE_PALE, ICE_BLUE, edge * 0.7F + t * 0.3F) : mix(ICE_BLUE, ICE_DEEP, edge * 0.6F + t * 0.2F);
                if (edge > 0.82F || Math.abs(d) * w < 0.7F) {
                    color = mix(color, ICE_WHITE, 0.75F);
                }
                // cracks: thin pale lines at an angle
                float crack = (t * h * 0.7F + d * w * 1.3F) % 23.0F;
                if (crack < 0.7F && edge < 0.8F) {
                    color = mix(color, ICE_WHITE, 0.6F);
                }
                if (hash(x + s.x, y + s.y) > 0.985F) {
                    color = ICE_WHITE;
                }
                // a little see-through away from the rims (the frost wings draw translucent)
                int alpha = edge > 0.82F ? 255 : 215;
                set(px, s, x, y, alpha << 24 | color & 0xFFFFFF);
            }
        }
    }

    private static void iceBand(int[] px, Sprite s) {
        int w = s.w, h = s.h;
        int shards = 8;
        for (int y = 0; y < h; y++) {
            float v = (y + 0.5F) / h;
            for (int x = 0; x < w; x++) {
                float u = (x + 0.5F) / w;
                float cell = u * shards;
                int index = (int) cell;
                float f = cell - index - 0.5F;
                float len = 0.55F + 0.4F * hash(index, 11);
                float half = 0.5F * (1.0F - clamp((v - 0.25F) / len, 0.0F, 1.0F));
                boolean root = v < 0.3F;
                if (!root && Math.abs(f) > half) {
                    set(px, s, x, y, 0);
                    continue;
                }
                int color = f < 0 ? ICE_PALE : ICE_BLUE;
                if (root) {
                    color = mix(ICE_WHITE, ICE_PALE, v / 0.3F);
                } else if (Math.abs(f) > half * 0.75F) {
                    color = mix(color, ICE_WHITE, 0.7F);
                }
                set(px, s, x, y, (root ? 255 : 225) << 24 | color & 0xFFFFFF);
            }
        }
    }

    // ---- membrane ----------------------------------------------------------------------------------------------------

    /**
     * A wing membrane for a triangle whose apex is at the wrist (UV (0, 0.5)) and whose far edge runs between two finger
     * tips (UV (1, 0) to (1, 1)). Each texel's place in the triangle (how far out, and where between the fingers) gives
     * the scalloped trailing edge, the fine veins and the light near the bones.
     */
    private static void membrane(int[] px, Sprite s, boolean scallop) {
        int w = s.w, h = s.h;
        for (int y = 0; y < h; y++) {
            float v = (y + 0.5F) / h;
            for (int x = 0; x < w; x++) {
                float u = (x + 0.5F) / w;
                // how far out (r) and where between the two fingers (a)
                float r = u;
                float a = r < 1.0E-3F ? 0.5F : (u - 1.0F + 2.0F * v) / (2.0F * u);
                if (a < -0.02F || a > 1.02F) {
                    // outside the triangle: keep the colour (bilinear edges) but no alpha
                    set(px, s, x, y, 0x00000000 | grey(0.8F) & 0xFFFFFF);
                    continue;
                }
                float edge = scallop ? 1.0F - 0.24F * (float) Math.pow(Math.sin(Math.PI * clamp(a, 0.0F, 1.0F)), 0.9) : 2.0F;
                if (r > edge) {
                    set(px, s, x, y, 0);
                    continue;
                }
                float lum = 0.78F + 0.14F * (1.0F - r);
                // veins: two fan lines between the fingers, and arcs across
                float vein = Math.min(Math.abs(a - 0.36F), Math.abs(a - 0.68F)) * r * w;
                if (vein < 0.7F) {
                    lum -= 0.14F;
                }
                float arc = (r * 7.0F) % 1.0F;
                if (arc < 0.05F && r > 0.2F) {
                    lum -= 0.05F;
                }
                // lighter where it stretches from a bone, darker at the free edge
                lum += 0.08F * (1.0F - smooth(0.0F, 0.12F, Math.min(a, 1.0F - a)));
                lum -= 0.12F * smooth(edge - 0.1F, edge, r);
                lum += 0.03F * (hash(x + s.x, y + s.y) - 0.5F);
                set(px, s, x, y, grey(lum));
            }
        }
    }

    // ---- butterfly (in colour) ---------------------------------------------------------------------------------------

    /**
     * A butterfly wing in the cosmetic's colours: {@code light} at the body fading to {@code dark} at the edge, black
     * veins and a black margin with pale spots. The forewing is a rounded triangle reaching up and out, the hindwing a
     * rounded lobe below it.
     */
    private static void butterfly(int[] px, Sprite s, boolean fore, int light, int dark, int ink) {
        int w = s.w, h = s.h;
        for (int y = 0; y < h; y++) {
            float v = (y + 0.5F) / h;
            for (int x = 0; x < w; x++) {
                float u = (x + 0.5F) / w;
                // distance from the root (0, 0.5 for the forewing's middle) and the wing's outline
                float r;
                float ang;
                float dx = u;
                float dy = fore ? (v - 0.92F) : (v - 0.06F);
                r = (float) Math.sqrt(dx * dx + dy * dy);
                ang = (float) Math.atan2(fore ? -dy : dy, dx);
                float outline;
                if (fore) {
                    // from along the top edge (ang ~ 1.2) round the tip (ang ~ 0.55) to the trailing edge (ang ~ 0)
                    outline = ang < -0.05F || ang > 1.35F ? 0.0F
                            : 1.04F * (float) Math.pow(Math.sin(clamp((ang + 0.05F) / 1.4F, 0.0F, 1.0F) * Math.PI), 0.55) * (0.78F + 0.28F * smooth(0.2F, 0.75F, ang));
                } else {
                    outline = ang < -0.1F || ang > 1.5F ? 0.0F
                            : 0.95F * (float) Math.pow(Math.sin(clamp((ang + 0.1F) / 1.6F, 0.0F, 1.0F) * Math.PI), 0.7) * (0.9F + 0.08F * (float) Math.sin(ang * 9.0F));
                }
                if (r > outline || outline <= 0.0F) {
                    set(px, s, x, y, 0);
                    continue;
                }
                float k = r / outline;
                int color = mix(light, dark, smooth(0.15F, 0.85F, k));
                // a soft pale flush near the body
                color = mix(color, 0xFFFFFFFF, 0.18F * (1.0F - smooth(0.0F, 0.35F, k)));
                // the margin, with a row of pale spots in it
                float margin = fore ? 0.80F : 0.78F;
                if (k > margin) {
                    color = ink;
                    float spots = fore ? 7.0F : 6.0F;
                    float cell = (ang / 1.4F) * spots;
                    float f = cell - (float) Math.floor(cell) - 0.5F;
                    float mid = (margin + 1.0F) / 2.0F;
                    if (f * f * 0.06F + (k - mid) * (k - mid) < 0.0018F) {
                        color = 0xFFFDF8EE;
                    }
                }
                // veins fanning from the root
                float veinCell = ang * (fore ? 6.5F : 5.5F);
                float vf = veinCell - Math.round(veinCell);
                if (Math.abs(vf) * r * w < 0.9F && k > 0.12F && k <= margin) {
                    color = mix(color, ink, 0.85F);
                }
                // one big eye spot on the forewing near the tip
                if (fore) {
                    float ex = u - 0.62F, ey = v - 0.36F;
                    float e = ex * ex + ey * ey * 0.55F;
                    if (e < 0.012F) {
                        color = e < 0.004F ? 0xFFFDF8EE : ink;
                    }
                }
                set(px, s, x, y, color);
            }
        }
    }
}
