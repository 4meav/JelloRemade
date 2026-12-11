package com.mentalfrostbyte.jello.debug.capture.gallery;

import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import org.newdawn.slick.Color;
import org.newdawn.slick.TrueTypeFont;
import org.newdawn.slick.opengl.Texture;

/**
 * Primitive gallery: the main visual-parity gate (docs/research/04 section 6.9 item 3).
 *
 * THIS FILE MUST STAY BYTE-IDENTICAL IN BOTH CLIENTS. It may only call RenderUtil,
 * RenderUtil2, ResourceRegistry, Resources, the Slick font/texture/color types and the
 * GalleryGL adapter. Canonical copy: SigmaRemade tests/visual/gallery/src/.
 *
 * Layout: every page is drawn four times, in four 320 x 720 bands at x = 0, 320, 640, 960,
 * over a black, white, mid-grey and photo background. Coordinates are Sigma units (window
 * pixels at scaleFactor 1), so a page fits a 1280 x 720 window; at 1920 x 1080 the area
 * outside the bands stays as the host left it.
 */
public final class PrimitiveGallery {
    public static final String[] PAGES = {
            "fills", "circles", "alpha", "transforms", "fonts-registry", "fonts-registry-shadow",
            "fonts-resources", "images", "gradients"
    };
    public static final int BAND_W = 320;
    public static final int BAND_H = 720;
    public static final int[] BAND_COLORS = {0xFF000000, 0xFFFFFFFF, 0xFF808080, 0};

    private static final float[] SUB = {0.0F, 0.25F, 0.5F};
    private static final float[] ALPHAS = {0.05F, 0.1F, 0.11F, 0.5F, 1.0F};
    private static final int RED = 0xFFE04040;
    private static final int GREEN = 0xFF30B050;
    private static final int BLUE = 0xFF2F7FE6;
    private static final int ORANGE = 0xFFE0A020;
    private static final int PURPLE = 0xFF9050D0;
    private static final int LABEL = 0xFFE0A020;
    private static final String SAMPLE = "Jello 5.1 AaBbGgQq 0123 ÄÖé";

    private final GalleryGL gl;

    public PrimitiveGallery(GalleryGL gl) {
        this.gl = gl;
    }

    public static int pageIndex(String name) {
        for (int i = 0; i < PAGES.length; i++) {
            if (PAGES[i].equals(name)) {
                return i;
            }
        }
        return -1;
    }

    /** Draws one page into the four bands. The alpha test starts as in a Sigma screen (ALWAYS). */
    public void draw(int page) {
        for (int band = 0; band < 4; band++) {
            float ox = band * BAND_W;
            this.gl.alphaFunc(GalleryGL.ALWAYS, 0.0F);
            this.background(band, ox);
            switch (page) {
                case 0 -> this.fills(ox);
                case 1 -> this.circles(ox);
                case 2 -> this.alpha(ox);
                case 3 -> this.transforms(ox);
                case 4 -> this.fontsRegistry(ox, false);
                case 5 -> this.fontsRegistry(ox, true);
                case 6 -> this.fontsResources(ox);
                case 7 -> this.images(ox);
                case 8 -> this.gradients(ox);
                default -> {
                }
            }
        }
        this.gl.alphaFunc(GalleryGL.ALWAYS, 0.0F);
    }

    /**
     * Blur page: the host draws the fixed blur-source photo before the blur pass and
     * nothing else; the gallery only drives the vanilla-1.16 blur through RenderUtil2.
     * Call once when the page opens.
     */
    public void beginBlur(int radius) {
        RenderUtil2.blur();
        RenderUtil2.setShaderParams(radius);
    }

    /** Re-applies the radius each frame (cheap; keeps the uniform set after resizes). */
    public void setBlurRadius(int radius) {
        RenderUtil2.setShaderParams(radius);
    }

    public void endBlur() {
        RenderUtil2.resetShaders();
    }

    // ------------------------------------------------------------------ backgrounds

    private void background(int band, float ox) {
        if (BAND_COLORS[band] != 0) {
            RenderUtil.drawRoundedRect2(ox, 0.0F, BAND_W, BAND_H, BAND_COLORS[band]);
        } else {
            RenderUtil.drawImage(ox, 0.0F, BAND_W, BAND_H, Resources.backgroundPNG, 0xFFFFFFFF, 0.0F, 0.0F,
                    BAND_W * 2.0F, BAND_H * 2.0F, false);
        }
    }

    private void label(float x, float y, String text) {
        this.gl.textState();
        RenderUtil.drawString(ResourceRegistry.JelloLightFont12, x, y, text, LABEL);
    }

    // ------------------------------------------------------------------ page 0: fills

    private void fills(float ox) {
        this.label(ox + 8, 4, "fills: subpixel 0/.25/.5, reversed corners");
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                float x = ox + 10 + i * 28 + SUB[i];
                float y = 22 + j * 18 + SUB[j];
                RenderUtil.drawRoundedRect2(x, y, 20, 12, RED);
                RenderUtil.drawRect(x + 100, y, x + 120, y + 12, RenderUtil2.applyAlpha(BLUE, 0.5F));
                RenderUtil.drawRoundedRect(x + 200, y, x + 220, y + 12, RenderUtil2.applyAlpha(GREEN, 0.75F));
            }
        }
        // reversed corners: the swapped coordinate is truncated to int
        RenderUtil.drawRect(ox + 40.75F, 96.5F, ox + 10.25F, 80.25F, GREEN);
        RenderUtil.drawRoundedRect(ox + 90.6F, 96.4F, ox + 60.3F, 80.7F, RenderUtil2.applyAlpha(PURPLE, 0.8F));
        RenderUtil.drawRect(ox + 110.5F, 80.5F, ox + 140.5F, 96.5F, ORANGE);

        this.label(ox + 8, 104, "rounded rect r = 1 2 3 5 8 12 20 30 (opaque / 50% / +.5)");
        float y = 122;
        int[] radii = {1, 2, 3, 5, 8, 12, 20, 30};
        for (int r : radii) {
            float h = 2 * r + 8;
            RenderUtil.drawRoundedRect(ox + 10, y, 80, h, r, BLUE);
            RenderUtil.drawRoundedRect(ox + 110, y, 80, h, r, RenderUtil2.applyAlpha(RED, 0.5F));
            RenderUtil.drawRoundedRect(ox + 210.5F, y + 0.5F, 80, h, r, RenderUtil2.applyAlpha(GREEN, 0.8F));
            y += h + 6;
        }

        this.label(ox + 8, y, "rounded button (double-blended centre)");
        y += 18;
        int[] buttonRadii = {3, 8, 16};
        for (int k = 0; k < 3; k++) {
            int r = buttonRadii[k];
            RenderUtil.drawRoundedButton(ox + 10 + k * 100, y, 80, 40, r, RenderUtil2.applyAlpha(BLUE, 0.5F));
            RenderUtil.drawRoundedButton(ox + 10 + k * 100, y + 48, 80, 40, r, PURPLE);
        }
        y += 96;

        this.label(ox + 8, y, "outlines 1px / 3px, bordered rect");
        y += 18;
        RenderUtil.method11428(ox + 10, y, ox + 90, y + 40, RED);
        RenderUtil.method11429(ox + 110, y, ox + 190, y + 40, 3, RenderUtil2.applyAlpha(BLUE, 0.6F));
        RenderUtil.method11430(ox + 210, y, ox + 290, y + 40, 4, RenderUtil2.applyAlpha(ORANGE, 0.5F), GREEN);
    }

    // ------------------------------------------------------------------ page 1: circles

    private void circles(float ox) {
        this.label(ox + 8, 4, "points D=2..16, offsets 0/.25/.5, alpha 1 | .5");
        int[] small = {2, 3, 4, 5, 6, 8, 10, 13, 16};
        float y = 24;
        for (int d : small) {
            float cy = y + d / 2.0F;
            for (int c = 0; c < 3; c++) {
                RenderUtil.drawCircle(ox + 30 + c * 50 + SUB[c], cy + SUB[c], d, RED);
                RenderUtil.drawCircle(ox + 180 + c * 50 + SUB[c], cy + SUB[c], d, RenderUtil2.applyAlpha(BLUE, 0.5F));
            }
            y += d + 8;
        }

        this.label(ox + 8, y, "points D=20..60, offsets 0/.5, alpha 1 | .5");
        y += 16;
        int[] large = {20, 25, 30, 40, 50, 60};
        for (int d : large) {
            float cy = y + d / 2.0F;
            RenderUtil.drawCircle(ox + 40, cy, d, GREEN);
            RenderUtil.drawCircle(ox + 120.5F, cy + 0.5F, d, GREEN);
            RenderUtil.drawCircle(ox + 200, cy, d, RenderUtil2.applyAlpha(PURPLE, 0.5F));
            RenderUtil.drawCircle(ox + 280.5F, cy + 0.5F, d, RenderUtil2.applyAlpha(PURPLE, 0.5F));
            y += d + 8;
        }

        this.label(ox + 8, y, "D=24 colours x alpha .05/.1/.11/.5/1");
        y += 16;
        int[] colors = {RED, GREEN, BLUE, 0xFFFFFFFF, 0xFF000000};
        for (int i = 0; i < colors.length; i++) {
            for (int a = 0; a < ALPHAS.length; a++) {
                RenderUtil.drawCircle(ox + 30 + a * 34, y + 14 + i * 30, 24, RenderUtil2.applyAlpha(colors[i], ALPHAS[a]));
            }
        }
    }

    // ------------------------------------------------------------------ page 2: alpha test

    private void alpha(float ox) {
        this.label(ox + 8, 4, "screen ctx: alpha test ALWAYS");
        this.alphaRows(ox, 24);
        this.gl.alphaFunc(GalleryGL.GREATER, 0.1F);
        this.label(ox + 8, 364, "HUD ctx: alpha test GREATER 0.1");
        this.alphaRows(ox, 384);
        this.gl.alphaFunc(GalleryGL.ALWAYS, 0.0F);
    }

    private void alphaRows(float ox, float y0) {
        for (int i = 0; i < ALPHAS.length; i++) {
            float a = ALPHAS[i];
            float y = y0 + i * 64;
            RenderUtil.drawRoundedRect2(ox + 8, y, 40, 26, RenderUtil2.applyAlpha(BLUE, a));
            RenderUtil.drawRoundedRect(ox + 56, y, 40, 26, 8, RenderUtil2.applyAlpha(RED, a));
            RenderUtil.drawCircle(ox + 118, y + 13, 24, RenderUtil2.applyAlpha(GREEN, a));
            RenderUtil.drawImage(ox + 138, y, 26, 26, Resources.checkPNG, a);
            this.gl.textState();
            RenderUtil.drawString(ResourceRegistry.JelloLightFont20, ox + 172, y, "Aa", RenderUtil2.applyAlpha(0xFFFFFFFF, a));
            this.gl.textState();
            RenderUtil.drawString(ResourceRegistry.JelloLightFont20, ox + 202, y, "Aa", RenderUtil2.applyAlpha(0xFF000000, a));
            RenderUtil.drawRoundedRect(ox + 236, y, 60, 26, 10.0F, a);
            this.gl.textState();
            RenderUtil.drawString(ResourceRegistry.JelloLightFont12, ox + 236, y + 34, "a=" + a, LABEL);
        }
    }

    // ------------------------------------------------------------------ page 3: transforms + scissor

    private void composite(float x, float y) {
        RenderUtil.drawRoundedRect(x, y, 60, 30, 8, BLUE);
        RenderUtil.drawCircle(x + 78, y + 15, 20, RED);
        RenderUtil.drawImage(x + 94, y + 3, 24, 24, Resources.checkPNG, 0xFFFFFFFF);
        this.gl.textState();
        RenderUtil.drawString(ResourceRegistry.JelloLightFont18, x, y + 32, "Scale", ORANGE);
    }

    private void transforms(float ox) {
        this.label(ox + 8, 4, "scale 0.8 / 1 / 1.25 about origin");
        float[] scales = {0.8F, 1.0F, 1.25F};
        for (int i = 0; i < 3; i++) {
            float x = ox + 10;
            float y = 22 + i * 62;
            this.gl.pushMatrix();
            this.gl.translate(x, y);
            this.gl.scale(scales[i], scales[i]);
            this.gl.translate(-x, -y);
            this.composite(x, y);
            this.gl.popMatrix();
        }

        this.label(ox + 168, 4, "rotate 15/45/90");
        float[] angles = {15.0F, 45.0F, 90.0F};
        for (int i = 0; i < 3; i++) {
            float cx = ox + 230;
            float cy = 60 + i * 80;
            this.gl.pushMatrix();
            this.gl.translate(cx, cy);
            this.gl.rotate(angles[i]);
            this.gl.translate(-cx, -cy);
            this.composite(cx - 50, cy - 20);
            this.gl.popMatrix();
        }

        this.label(ox + 8, 270, "nested scissor (modelview), int scissor, scissor under scale");
        RenderUtil.startScissor(ox + 10, 290, 300, 120);
        RenderUtil.drawRoundedRect2(ox, 280, BAND_W, 140, RenderUtil2.applyAlpha(BLUE, 0.4F));
        RenderUtil.startScissor(ox + 40.5F, 300.5F, 200, 90);
        RenderUtil.drawRoundedRect2(ox, 280, BAND_W, 140, RenderUtil2.applyAlpha(RED, 0.5F));
        RenderUtil.startScissor(ox + 150, 280, 150, 80);
        RenderUtil.drawRoundedRect2(ox, 280, BAND_W, 140, GREEN);
        RenderUtil.drawCircle(ox + 200, 330, 60, PURPLE);
        RenderUtil.restoreScissor();
        RenderUtil.drawCircle(ox + 60, 340, 50, ORANGE);
        RenderUtil.restoreScissor();
        RenderUtil.restoreScissor();

        RenderUtil.drawBlurredBackground((int) ox + 10, 430, (int) ox + 150, 480);
        RenderUtil.drawRoundedRect2(ox, 420, 200, 80, RenderUtil2.applyAlpha(ORANGE, 0.8F));
        RenderUtil.restoreScissor();

        this.gl.pushMatrix();
        this.gl.translate(ox + 170, 430);
        this.gl.scale(1.25F, 1.25F);
        this.gl.translate(-(ox + 170), -430);
        RenderUtil.drawBlurredBackground(ox + 170.0F, 430.0F, ox + 280.0F, 470.0F);
        RenderUtil.drawRoundedRect2(ox + 160, 420, 160, 80, RenderUtil2.applyAlpha(PURPLE, 0.8F));
        RenderUtil.restoreScissor();
        this.gl.popMatrix();

        this.label(ox + 8, 520, "scale+rotate, rotated rounded rect (corner scissor quirk)");
        float cx = ox + 90;
        float cy = 600;
        this.gl.pushMatrix();
        this.gl.translate(cx, cy);
        this.gl.rotate(30.0F);
        this.gl.scale(1.25F, 1.25F);
        this.gl.translate(-cx, -cy);
        this.composite(cx - 60, cy - 25);
        this.gl.popMatrix();

        float rx = ox + 240;
        float ry = 610;
        this.gl.pushMatrix();
        this.gl.translate(rx, ry);
        this.gl.rotate(20.0F);
        this.gl.translate(-rx, -ry);
        RenderUtil.drawRoundedRect(rx - 50, ry - 30, 100, 60, 14, RenderUtil2.applyAlpha(GREEN, 0.9F));
        this.gl.popMatrix();
    }

    // ------------------------------------------------------------------ pages 4-6: fonts

    private static TrueTypeFont[] registryFonts() {
        return new TrueTypeFont[]{
                ResourceRegistry.JelloLightFont12, ResourceRegistry.JelloLightFont14, ResourceRegistry.JelloLightFont18,
                ResourceRegistry.JelloLightFont20, ResourceRegistry.JelloLightFont24, ResourceRegistry.JelloLightFont25,
                ResourceRegistry.JelloLightFont28, ResourceRegistry.JelloLightFont36, ResourceRegistry.JelloLightFont40,
                ResourceRegistry.JelloLightFont50, ResourceRegistry.RegularFont20, ResourceRegistry.RegularFont40,
                ResourceRegistry.JelloMediumFont20, ResourceRegistry.JelloMediumFont25, ResourceRegistry.JelloMediumFont40,
                ResourceRegistry.JelloMediumFont50, ResourceRegistry.JelloLightFont18_1, ResourceRegistry.JelloMediumFont20_1,
                ResourceRegistry.DefaultClientFont
        };
    }

    private static final String[] REGISTRY_NAMES = {
            "L12", "L14", "L18", "L20", "L24", "L25", "L28", "L36", "L40", "L50", "R20", "R40",
            "M20", "M25", "M40", "M50", "L18 glow", "M20 glow", "default x2"
    };

    private void fontsRegistry(float ox, boolean shadow) {
        TrueTypeFont[] fonts = registryFonts();
        float y = 2;
        for (int i = 0; i < fonts.length; i++) {
            TrueTypeFont f = fonts[i];
            String text = fonts[i].getHeight() > 30 ? "AaQq 5.1" : SAMPLE;
            this.gl.textState();
            RenderUtil.drawString(f, ox + 6, y, text, i % 2 == 0 ? 0xFFFFFFFF : ORANGE,
                    FontSizeAdjust.field14488, FontSizeAdjust.field14489, shadow);
            this.gl.textState();
            RenderUtil.drawString(ResourceRegistry.JelloLightFont12, ox + 314, y, REGISTRY_NAMES[i], LABEL,
                    FontSizeAdjust.WIDTH_NEGATE, FontSizeAdjust.field14489, false);
            y += Math.min(f.getHeight(), 60) - 2;
        }
    }

    private void fontsResources(float ox) {
        TrueTypeFont[] fonts = {
                Resources.regular12, Resources.regular15, Resources.regular17, Resources.regular20, Resources.regular25,
                Resources.regular28, Resources.bold14, Resources.bold16, Resources.bold18, Resources.bold22,
                Resources.medium17
        };
        float y = 2;
        for (int i = 0; i < fonts.length; i++) {
            this.gl.textState();
            RenderUtil.drawString(fonts[i], ox + 6, y, SAMPLE, i % 2 == 0 ? 0xFFFFFFFF : BLUE);
            y += fonts[i].getHeight();
            this.gl.textState();
            RenderUtil.drawString(fonts[i], ox + 6, y, SAMPLE, ORANGE, FontSizeAdjust.field14488, FontSizeAdjust.field14489, true);
            y += fonts[i].getHeight() + 2;
        }

        this.label(ox + 8, y + 4, "FontSizeAdjust: centre / right / v-centre / bottom");
        y += 24;
        RenderUtil.drawRoundedRect2(ox + 160, y, 1, 90, RED);
        this.gl.textState();
        RenderUtil.drawString(ResourceRegistry.JelloLightFont20, ox + 160, y, "centred", 0xFFFFFFFF,
                FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2, FontSizeAdjust.field14489, false);
        this.gl.textState();
        RenderUtil.drawString(ResourceRegistry.JelloLightFont20, ox + 160, y + 24, "right", 0xFFFFFFFF,
                FontSizeAdjust.WIDTH_NEGATE, FontSizeAdjust.field14489, false);
        RenderUtil.drawRoundedRect2(ox + 10, y + 64, 300, 1, RED);
        this.gl.textState();
        RenderUtil.drawString(ResourceRegistry.JelloMediumFont25, ox + 20, y + 64, "v-centre", ORANGE,
                FontSizeAdjust.field14488, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2, false);
        this.gl.textState();
        RenderUtil.drawString(ResourceRegistry.JelloMediumFont25, ox + 170, y + 64, "bottom", ORANGE,
                FontSizeAdjust.field14488, FontSizeAdjust.HEIGHT_NEGATE, true);
        y += 80;

        this.label(ox + 8, y, "text alpha .05/.1/.11/.5/1 and direct Slick drawString");
        y += 18;
        for (int a = 0; a < ALPHAS.length; a++) {
            this.gl.textState();
            RenderUtil.drawString(ResourceRegistry.JelloLightFont25, ox + 8 + a * 60, y, "Ag", RenderUtil2.applyAlpha(0xFFFFFFFF, ALPHAS[a]));
            this.gl.textState();
            RenderUtil.drawString(ResourceRegistry.JelloLightFont25, ox + 38 + a * 60, y, "Ag", RenderUtil2.applyAlpha(0xFF000000, ALPHAS[a]));
        }
        y += 30;
        this.gl.textState();
        ResourceRegistry.JelloLightFont20.drawString(ox + 8.4F, y + 0.4F, "Slick 8.4,+.4", new Color(1.0F, 0.6F, 0.2F, 1.0F));
        this.gl.textState();
        ResourceRegistry.JelloMediumFont20.drawString(ox + 160, y, "Slick a=.35", new Color(0.0F, 0.0F, 0.0F, 0.35F));
    }

    // ------------------------------------------------------------------ page 7: images, shadows, panels

    private void images(float ox) {
        this.label(ox + 8, 4, "drawImage mag NEAREST(true) / LINEAR(false), minify, sub-image");
        Texture icon = Resources.checkPNG;
        RenderUtil.drawImage(ox + 10, 22, 48, 48, icon, 0xFFFFFFFF, true);
        RenderUtil.drawImage(ox + 66, 22, 48, 48, icon, 0xFFFFFFFF, false);
        RenderUtil.drawImage(ox + 122.4F, 22.6F, 70.5F, 70.5F, Resources.waypointPNG, RenderUtil2.applyAlpha(ORANGE, 0.9F), true);
        RenderUtil.drawImage(ox + 200, 22, 110, 34, Resources.logoLargePNG, 0xFFFFFFFF);
        RenderUtil.drawImage(ox + 200, 60, 55, 17, Resources.logoLargePNG, RenderUtil2.applyAlpha(0xFFFFFFFF, 0.6F), false);
        RenderUtil.drawImage(ox + 10, 100, 120, 60, Resources.backgroundPNG, 0xFFFFFFFF, 300.0F, 200.0F, 240.0F, 120.0F);
        RenderUtil.drawTexture(ox + 140, 100, 60, 60, Resources.multiplayerPNG, 0xFFFFFFFF);
        RenderUtil.drawImage(ox + 210, 100, 60, 60, Resources.multiplayerPNG, RenderUtil2.applyAlpha(BLUE, 0.7F));

        this.label(ox + 8, 172, "shadow 9-slice size 5/10/20 alpha .5/1, inner shadow");
        float[] sizes = {5.0F, 10.0F, 20.0F};
        for (int i = 0; i < 3; i++) {
            float x = ox + 30 + i * 96;
            RenderUtil.drawRoundedRect(x, 210, 50, 40, sizes[i], 1.0F);
            RenderUtil.drawRoundedRect(x, 290, 50, 40, sizes[i], 0.5F);
            RenderUtil.drawRoundedRect2(x, 290, 50, 40, 0xFFF0F0F0);
        }
        RenderUtil.method11464(ox + 20, 360, 120, 60, 14.0F, 0.8F);
        RenderUtil.drawRoundedRect(ox + 180, 360, 110, 60, 30.0F, 0.7F);

        this.label(ox + 8, 432, "floating panels (method11465 / 11467)");
        RenderUtil.method11465((int) ox + 40, 480, 110, 90, RenderUtil2.applyAlpha(0xFFFAFAFA, 0.95F));
        RenderUtil.method11467((int) ox + 190, 480, 100, 90, RenderUtil2.applyAlpha(0xFFFAFAFA, 0.95F));

        this.label(ox + 8, 610, "icons tinted, alpha 0.35");
        Texture[] icons = {Resources.singleplayerPNG, Resources.optionsPNG, Resources.altPNG, Resources.shopPNG, Resources.searchPNG};
        for (int i = 0; i < icons.length; i++) {
            RenderUtil.drawImage(ox + 10 + i * 60, 630, 48, 48, icons[i], i % 2 == 0 ? 0xFFFFFFFF : RenderUtil2.applyAlpha(RED, 0.35F));
        }
    }

    // ------------------------------------------------------------------ page 8: gradients, arcs, masks

    private void gradients(float ox) {
        int x = (int) ox;
        this.label(ox + 8, 4, "drawQuad 4-corner, vertical gradient, triangles");
        RenderUtil.drawQuad(x + 10, 22, x + 150, 102, RED, GREEN, BLUE, RenderUtil2.applyAlpha(0xFFFFFFFF, 0.2F));
        RenderUtil.method11431(x + 160, 22, x + 230, 102, BLUE, RenderUtil2.applyAlpha(ORANGE, 0.3F));
        RenderUtil.method11434(ox + 240, 102, ox + 310, 102, ox + 275.5F, 22.5F, PURPLE);
        RenderUtil.method11434(ox + 240, 30, ox + 300.25F, 90.75F, ox + 245, 95, RenderUtil2.applyAlpha(GREEN, 0.5F));

        this.label(ox + 8, 112, "filled arcs: full, 0-90, 45-300, alpha 1 / .4 (AA rim only > .5)");
        RenderUtil.drawFilledArc(ox + 40, 170, 30, BLUE);
        RenderUtil.drawFilledArc(ox + 110, 170, 0.0F, 90.0F, 30, RED);
        RenderUtil.drawFilledArc(ox + 180, 170, 45.0F, 300.0F, 30, GREEN);
        RenderUtil.drawFilledArc(ox + 250, 170, 0.0F, 360.0F, 34, 20, PURPLE);
        RenderUtil.drawFilledArc(ox + 40, 240, 30, RenderUtil2.applyAlpha(BLUE, 0.4F));
        RenderUtil.drawFilledArc(ox + 110.5F, 240.5F, 0.0F, 180.0F, 30, RenderUtil2.applyAlpha(RED, 0.4F));

        this.label(ox + 8, 280, "category box (polygon smooth), sizes 8/14/22");
        RenderUtil.renderCategoryBox(ox + 20, 300, 8, ORANGE, 0xFF000000);
        RenderUtil.renderCategoryBox(ox + 60, 300, 14, BLUE, 0xFFFFFFFF);
        RenderUtil.renderCategoryBox(ox + 120, 300, 22, RenderUtil2.applyAlpha(GREEN, 0.6F), RED);

        this.label(ox + 8, 350, "stencil mask: rounded button shape, photo content");
        RenderUtil.initStencilBuffer();
        RenderUtil.drawRoundedButton(ox + 10, 370, 140, 90, 20, 0xFFFFFFFF);
        RenderUtil.drawCircle(ox + 230, 415, 70, 0xFFFFFFFF);
        RenderUtil.configureStencilTest();
        RenderUtil.drawImage(ox, 360, BAND_W, 110, Resources.backgroundPNG, 0xFFFFFFFF, 600.0F, 400.0F, BAND_W, 110.0F);
        RenderUtil.restorePreviousStencilBuffer();

        this.label(ox + 8, 480, "colour math: shiftTowardsBlack / shiftTowardsOther");
        for (int i = 0; i <= 10; i++) {
            float t = i / 10.0F;
            RenderUtil.drawRoundedRect2(ox + 8 + i * 28, 500, 26, 30, RenderUtil2.shiftTowardsBlack(ORANGE, t));
            RenderUtil.drawRoundedRect2(ox + 8 + i * 28, 534, 26, 30, RenderUtil2.shiftTowardsOther(BLUE, RED, t));
        }
    }
}
