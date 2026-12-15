package com.mentalfrostbyte.jello.ui6;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;

/**
 * The Jello UI 6 scale model.
 *
 * <p>Layout is in <b>logical units</b>. One logical unit is one pixel of the 1920x1080 design at 100% UI scale, which is
 * what the old Jello screens were drawn in, so numbers from them carry over unchanged. A logical unit becomes
 * {@link #get()} <b>physical pixels</b> (framebuffer pixels), and everything UI 6 draws is rasterised at that physical
 * resolution: shapes by distance field, text from an atlas of the final pixel size, images with mipmaps.
 *
 * <p>The scale follows Minecraft's GUI scale: {@code guiScale / REFERENCE_GUI_SCALE}. GUI scale 2 is 100%, which at 1080p
 * is the size the old UI had. A 4K window with the proportional GUI scale 4 therefore gets 2.0: the same size on screen
 * as 1080p at GUI scale 2, with four times the pixels. {@link #setOverride} (or {@code -Dsigma.ui6.scale=1.25}) replaces
 * the GUI scale with an absolute physical-pixels-per-unit value; 0 follows the GUI scale again.
 */
public final class Ui6Scale {
    /** The Minecraft GUI scale that gives 100%. */
    public static final float REFERENCE_GUI_SCALE = 2.0F;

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

    /** Physical pixels per logical unit. */
    public static float get() {
        float o = override;
        return o > 0.0F ? o : guiScale() / REFERENCE_GUI_SCALE;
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
        return (float) (mc.mouseHandler.xpos() * ratio / get());
    }

    public static float mouseY() {
        Minecraft mc = Minecraft.getInstance();
        Window window = mc.getWindow();
        double ratio = (double) window.getHeight() / Math.max(1, window.getScreenHeight());
        return (float) (mc.mouseHandler.ypos() * ratio / get());
    }
}
