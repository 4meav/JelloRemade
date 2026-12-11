package com.mentalfrostbyte.jello.util.game.render;

/**
 * The "HQ in-game blur" of 1.16: GUI elements report the screen area they cover with {@link #drawBlur}, and after the
 * world renders the engine blurs that area of the main framebuffer (two-pass {@code blur} post chain, radius 35) for
 * the elements to draw on top of.
 * <p>
 * On 26.x the post chain and the render hook are Phase 1 work (lane B, blur116); until then only the region
 * bookkeeping runs, and {@link #endBlur()} draws nothing.
 */
public class BlurEngine {
    /** Smallest x and y of the reported areas this frame (1.16 started from the framebuffer size). */
    public static int frameBuffWidth = Integer.MAX_VALUE;
    public static int frameBuffHeight = Integer.MAX_VALUE;
    /** Largest right and bottom edges of the reported areas this frame. */
    public static int screenWidth = 0;
    public static int screenHeight = 0;

    /** 1.16 registered the packet and 3D-render listeners here; the 26.x hook comes with blur116. */
    public void init() {
    }

    public static void drawBlur(int var0, int var1, int var2, int var3) {
        frameBuffWidth = Math.min(var0, frameBuffWidth);
        frameBuffHeight = Math.min(var1, frameBuffHeight);
        screenWidth = Math.max(var0 + var2, screenWidth);
        screenHeight = Math.max(var1 + var3, screenHeight);
    }

    /** Draws the blurred framebuffer under the current element; nothing until blur116 lands. */
    public static void endBlur() {
    }
}
