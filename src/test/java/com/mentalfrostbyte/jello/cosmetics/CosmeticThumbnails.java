package com.mentalfrostbyte.jello.cosmetics;

/**
 * The Wardrobe's thumbnails: each cosmetic's real model, rendered by {@link CosmeticRaster} from a fixed camera for its
 * category, on a clear background with a soft shadow under it. The client and the launcher both show these pictures
 * (baked into {@code assets/sigma/gui/jello/cosmetics/<id>.png}).
 * <ul>
 *   <li>wings: on a plain body, from behind and a little to the side, wings raised, as if mid-beat;</li>
 *   <li>halos: from the front and above, with their glow;</li>
 *   <li>hats: on a plain head, from the front and above;</li>
 *   <li>capes: hanging from a plain body, from behind and to the side;</li>
 *   <li>pets: from the front and to the side.</li>
 * </ul>
 */
final class CosmeticThumbnails {
    static final int SIZE = 256;
    private static final int SAMPLES = 4;
    /** The plain head and body the hats, wings and capes are shown on. */
    static final int MANNEQUIN = 0xFFE3E6EB;

    private CosmeticThumbnails() {
    }

    /** The thumbnail, ARGB rows with straight alpha. */
    static int[] render(Cosmetic cosmetic) {
        CosmeticRaster raster = new CosmeticRaster();
        draw(raster, cosmetic);
        int[] picture = raster.render(SIZE, SAMPLES);
        return withShadow(picture, SIZE);
    }

    /** Puts the cosmetic's model into the raster and points the camera at it. */
    static void draw(CosmeticRaster raster, Cosmetic cosmetic) {
        Mesh m = new Mesh(raster);
        float fill = 0.84F;
        switch (cosmetic.category()) {
            case WINGS -> {
                WingPose pose = new WingPose().set(1.0F, 0.55F);
                pose.lag = 0.1F;
                pose.time = 0.8F;
                raster.begin(CosmeticPass.CUTOUT, false);
                torso(m);
                for (CosmeticPass pass : CosmeticPass.values()) {
                    raster.begin(pass, WingRig.glows(cosmetic));
                    WingRig.draw(m, cosmetic, pose, false, pass);
                }
                raster.yaw = 142.0F;
                raster.pitch = 14.0F;
                fill = 0.92F;
            }
            case HALOS -> {
                raster.begin(CosmeticPass.CUTOUT, true);
                HaloModel.draw(m, cosmetic, false, CosmeticPass.CUTOUT, 1.0F);
                raster.begin(CosmeticPass.GLOW, true);
                HaloModel.draw(m, cosmetic, false, CosmeticPass.GLOW, 1.0F);
                raster.yaw = 20.0F;
                raster.pitch = 30.0F;
                fill = 0.9F;
            }
            case HATS -> {
                raster.begin(CosmeticPass.CUTOUT, false);
                m.box(-4.0F, -8.0F, -4.0F, 4.0F, 0.0F, 4.0F, MANNEQUIN);
                CosmeticModels.hat(m, cosmetic);
                raster.yaw = 32.0F;
                raster.pitch = 18.0F;
                fill = 0.8F;
            }
            case CAPES -> {
                raster.begin(CosmeticPass.CUTOUT, false);
                torso(m);
                raster.texture(CapePainter.paint(cosmetic), CapePainter.W, CapePainter.H);
                cape(m, 0.16F);
                raster.yaw = 166.0F;
                raster.pitch = 10.0F;
                fill = 0.84F;
            }
            case PETS -> {
                raster.begin(CosmeticPass.CUTOUT, false);
                CosmeticModels.pet(m, cosmetic, 0.6F, 0.0F);
                raster.begin(CosmeticPass.TRANSLUCENT, false);
                CosmeticModels.petTranslucent(m, cosmetic, 0.6F);
                raster.yaw = 35.0F;
                raster.pitch = 12.0F;
                fill = 0.74F;
            }
            default -> {
            }
        }
        raster.fit(SIZE, fill);
    }

    /** A plain body, neck to waist, for the wings and capes to hang on. */
    static void torso(Mesh m) {
        m.box(-4.0F, 0.0F, -2.0F, 4.0F, 12.0F, 2.0F, MANNEQUIN);
    }

    /**
     * The cape as Minecraft's cape model draws it: a 10 x 16 x 1 panel hinged at the top of the back, swung out by
     * {@code angle} radians, the outer face from the texture's first face and the inner one from its second.
     */
    static void cape(Mesh m, float angle) {
        float c = (float) Math.cos(angle), s = (float) Math.sin(angle);
        float tw = 64.0F, th = 32.0F;
        // corners: x, then y down the cape, then depth (0 against the back, 1 outside)
        float[][] p = new float[8][3];
        for (int i = 0; i < 8; i++) {
            float x = (i & 1) == 0 ? -5.0F : 5.0F, y = (i & 2) == 0 ? 0.0F : 16.0F, d = (i & 4) == 0 ? 0.0F : 1.0F;
            p[i][0] = x;
            p[i][1] = y * c - d * s;
            p[i][2] = 2.0F + y * s + d * c;
        }
        int w = 0xFFFFFFFF;
        // outer face (u 1..11), seen from behind: mirrored so the cape reads the same as in game
        face(m, p[4], p[5], p[7], p[6], w, 1 / tw, 1 / th, 11 / tw, 17 / th, true);
        // inner face (u 12..22)
        face(m, p[1], p[0], p[2], p[3], w, 12 / tw, 1 / th, 22 / tw, 17 / th, true);
        // edges: the sides' gradient (u 0..1 and 11..12) and the top
        face(m, p[0], p[4], p[6], p[2], w, 0 / tw, 1 / th, 1 / tw, 17 / th, true);
        face(m, p[5], p[1], p[3], p[7], w, 11 / tw, 1 / th, 12 / tw, 17 / th, true);
        face(m, p[0], p[1], p[5], p[4], w, 1 / tw, 0 / th, 11 / tw, 1 / th, true);
        face(m, p[6], p[7], p[3], p[2], w, 11 / tw, 0 / th, 21 / tw, 1 / th, true);
    }

    /** A quad top-left, top-right, bottom-right, bottom-left with the texture rectangle u0, v0 .. u1, v1. */
    private static void face(Mesh m, float[] a, float[] b, float[] c, float[] d, int color, float u0, float v0, float u1, float v1, boolean out) {
        m.flat(a[0], a[1], a[2], color, u0, v0, d[0], d[1], d[2], color, u0, v1, c[0], c[1], c[2], color, u1, v1, b[0], b[1], b[2], color, u1, v0);
    }

    /** Adds a soft shadow below the picture's shape (a blurred, darkened copy, dropped and squashed a little). */
    static int[] withShadow(int[] px, int size) {
        float[] mask = new float[size * size];
        int drop = size / 40;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int sy = y - drop;
                if (sy >= 0) {
                    mask[y * size + x] = (px[sy * size + x] >>> 24) / 255.0F;
                }
            }
        }
        mask = blur(mask, size, size / 28);
        int[] out = new int[size * size];
        int shadow = 0x1A2236;
        for (int i = 0; i < out.length; i++) {
            float sa = mask[i] * 0.28F;
            float a = (px[i] >>> 24) / 255.0F;
            float outA = a + sa * (1.0F - a);
            if (outA <= 0.0F) {
                continue;
            }
            float r = ((px[i] >> 16 & 255) * a + (shadow >> 16 & 255) * sa * (1.0F - a)) / outA;
            float g = ((px[i] >> 8 & 255) * a + (shadow >> 8 & 255) * sa * (1.0F - a)) / outA;
            float b = ((px[i] & 255) * a + (shadow & 255) * sa * (1.0F - a)) / outA;
            out[i] = Math.round(outA * 255) << 24 | Math.round(r) << 16 | Math.round(g) << 8 | Math.round(b);
        }
        return out;
    }

    private static float[] blur(float[] in, int size, int radius) {
        float[] a = in.clone(), b = new float[in.length];
        for (int pass = 0; pass < 3; pass++) {
            boxBlur(a, b, size, radius, true);
            boxBlur(b, a, size, radius, false);
        }
        return a;
    }

    private static void boxBlur(float[] src, float[] dst, int size, int r, boolean horizontal) {
        float n = 2 * r + 1;
        for (int line = 0; line < size; line++) {
            float sum = 0;
            for (int k = -r; k <= r; k++) {
                sum += at(src, size, line, k, horizontal);
            }
            for (int i = 0; i < size; i++) {
                dst[horizontal ? line * size + i : i * size + line] = sum / n;
                sum += at(src, size, line, i + r + 1, horizontal) - at(src, size, line, i - r, horizontal);
            }
        }
    }

    private static float at(float[] src, int size, int line, int i, boolean horizontal) {
        if (i < 0 || i >= size) {
            return 0.0F;
        }
        return horizontal ? src[line * size + i] : src[i * size + line];
    }
}
