package com.mentalfrostbyte.jello.ui6;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import com.mentalfrostbyte.compat.MouseCompat;

/**
 * The Jello UI 6 scale model.
 *
 * <p>Layout is in <b>logical units</b>. One logical unit is one pixel of the 1920x1080 design at 100% UI scale, which is
 * what the old Jello screens were drawn in, so numbers from them carry over unchanged. A logical unit becomes
 * {@link #get()} <b>physical pixels</b> (framebuffer pixels), and everything UI 6 draws is rasterised at that physical
 * resolution: shapes by distance field, text from an atlas of the final pixel size, images with mipmaps.
 *
 * <p>The scale, in order:
 * <ol>
 *   <li>{@link #setOverride} (or {@code -Dsigma.ui6.scale=1.25}): an absolute physical-pixels-per-unit value; 0 turns it off.</li>
 *   <li>Minecraft's GUI scale setting is <b>Auto</b>: UI 6 keeps the old Jello size, {@code pixelRatio x autoUiScale} (see
 *       {@link #autoUiScale}): 100% up to a little past a 1920x1080 window, then 125% (2560x1440), 150% (2880x1800) and
 *       200% (3840x2160), measured in window pixels, so a Retina window does not count its extra pixels twice. Vanilla's
 *       own Auto (4 on 1080p, 9 on 4K) is not followed.</li>
 *   <li>An explicit GUI scale: {@code guiScale / REFERENCE_GUI_SCALE}. GUI scale 2 is 100%, which at 1080p is the size
 *       the old UI had. A 4K window with GUI scale 4 therefore gets 2.0: the same size on screen as 1080p at GUI scale 2,
 *       with four times the pixels.</li>
 * </ol>
 */
public final class Ui6Scale {
    /** The Minecraft GUI scale that gives 100%. */
    public static final float REFERENCE_GUI_SCALE = 2.0F;

    private static final float[] AUTO_STEPS = {1.25F, 1.5F, 2.0F};

    private static volatile float override = parse(System.getProperty("sigma.ui6.scale"));

    private Ui6Scale() {
    }

    private static float parse(String text) {
        if (text == null) {
            return 0.0F;
        }

        try {
            return Math.max(0.0F, Float.parseFloat(text.trim()));
        } catch (NumberFormatException e) {
            return 0.0F;
        }
    }

    /** Sets the absolute scale (physical px per logical unit), or 0 to follow Minecraft's GUI scale. */
    public static void setOverride(float physicalPerLogical) {
        override = Math.max(0.0F, physicalPerLogical);
    }

    public static float override() {
        return override;
    }

    /** Minecraft's integer GUI scale. */
    public static int guiScale() {
        return Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
    }

    /** True when the GUI scale <i>setting</i> is Auto (vanilla stores it as 0). */
    public static boolean guiScaleIsAuto() {
        return Minecraft.getInstance().options.guiScale().get() == 0;
    }

    /** Framebuffer pixels per window pixel: 1 on Windows, 2 on a Retina display. */
    public static float pixelRatio() {
        Window window = Minecraft.getInstance().getWindow();
        int winW = Math.max(1, window.getScreenWidth());
        int winH = Math.max(1, window.getScreenHeight());
        float ratio = Math.max((float) window.getWidth() / winW, (float) window.getHeight() / winH);
        return ratio > 0.0F ? ratio : 1.0F;
    }

    /**
     * The UI scale Auto picks for a window of this size in window pixels: 1, or the largest of 1.25, 1.5 and 2.0 the
     * window fits, measured against 1920x1080 on the tighter axis with 7% slack (a maximised window loses its title and
     * task bars). 2560x1440 gives 1.25, 2880x1800 1.5, 3840x2160 2.0; never below 1.
     * Same rule as SigmaFrame.autoUiScale in lane F2 (c66894b7): share one helper if F2 merges.
     */
    public static float autoUiScale(int windowWidth, int windowHeight) {
        float fit = Math.min(windowWidth / 1920.0F, windowHeight / 1080.0F);
        float scale = 1.0F;
        for (float step : AUTO_STEPS) {
            if (fit >= step * 0.93F) {
                scale = step;
            }
        }

        return scale;
    }

    /** Physical pixels per logical unit. */
    public static float get() {
        float o = override;
        if (o > 0.0F) {
            return o;
        }

        if (guiScaleIsAuto()) {
            Window window = Minecraft.getInstance().getWindow();
            return pixelRatio() * autoUiScale(window.getScreenWidth(), window.getScreenHeight());
        }

        return guiScale() / REFERENCE_GUI_SCALE;
    }

    public static float toPhysical(float logical) {
        return logical * get();
    }

    public static float toLogical(float physical) {
        return physical / get();
    }

    /** Framebuffer width in physical pixels. */
    public static int framebufferWidth() {
        return Minecraft.getInstance().getWindow().getWidth();
    }

    public static int framebufferHeight() {
        return Minecraft.getInstance().getWindow().getHeight();
    }

    /** Window width in logical units. */
    public static float logicalWidth() {
        return framebufferWidth() / get();
    }

    public static float logicalHeight() {
        return framebufferHeight() / get();
    }

    /** The mouse x in logical units (the window position scaled to framebuffer pixels, then to logical). */
    public static float mouseX() {
        Minecraft mc = Minecraft.getInstance();
        Window window = mc.getWindow();
        double ratio = (double) window.getWidth() / Math.max(1, window.getScreenWidth());
        return (float) (MouseCompat.xpos(mc.mouseHandler) * ratio / get());
    }

    public static float mouseY() {
        Minecraft mc = Minecraft.getInstance();
        Window window = mc.getWindow();
        double ratio = (double) window.getHeight() / Math.max(1, window.getScreenHeight());
        return (float) (MouseCompat.ypos(mc.mouseHandler) * ratio / get());
    }
}
