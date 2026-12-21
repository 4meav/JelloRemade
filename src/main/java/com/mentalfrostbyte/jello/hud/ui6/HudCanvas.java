package com.mentalfrostbyte.jello.hud.ui6;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.hud.Ui6Hud;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * UI 6 drawing from code that runs inside a Sigma frame (the HUD pass, the HUD editor's previews, Jello's widget
 * screens). The frame's current scissor and transform are carried over, so the user's move and resize that a module
 * pushed ({@code ModuleHudElement}), or that the pass pushed for a registry element, apply here too.
 *
 * <p>Inside {@link #draw} one unit is one Sigma unit, a window pixel, whatever the GUI scale: the HUD keeps its size and
 * layout, and ported elements stack with the old ones. So {@code ModuleHudElement.track} and element sizes take the same
 * numbers the drawing does. Jello's widget screens draw through here too ({@code gui/ui6/GuiUx}): they are laid out in the
 * same units.
 */
public final class HudCanvas {
    private HudCanvas() {
    }

    /** One canvas for all of a frame's calls: a canvas each would allocate its batch buffers hundreds of times a frame. */
    private static Ui6Canvas shared;
    private static GuiGraphicsExtractor sharedGraphics;
    private static float sharedUnit;
    private static long sharedWindow;
    private static boolean busy;

    /** One shape from its numbers; pass a lambda that captures nothing, so a call allocates no painter. */
    @FunctionalInterface
    public interface Shape {
        void paint(Ui6Canvas canvas, float x, float y, float w, float h, float r, int color);
    }

    /** Runs {@code painter} on a canvas placed and clipped like the frame's current state. Does nothing outside a frame. */
    public static void draw(Consumer<Ui6Canvas> painter) {
        draw(painter, null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0);
    }

    /** {@link #draw(Consumer)} for one {@link Shape}: {@code shape.paint(canvas, x, y, w, h, r, color)}. */
    public static void draw(Shape shape, float x, float y, float w, float h, float r, int color) {
        draw(null, shape, x, y, w, h, r, color);
    }

    private static void draw(@Nullable Consumer<Ui6Canvas> painter, @Nullable Shape shape, float x, float y, float w, float h,
                             float r, int color) {
        GuiGraphicsExtractor graphics = SigmaFrame.graphics();
        if (graphics == null) {
            return;
        }

        SigmaFrame.flush();
        float density = Ui6Hud.density();
        float unit = Ui6Scale.get() * density;
        // a canvas also keeps the window's size at the time it was made
        long window = (long) Ui6Scale.framebufferWidth() << 32 | Ui6Scale.framebufferHeight();
        Ui6Canvas canvas = busy ? new Ui6Canvas(graphics, density) : shared;
        if (canvas == null || !busy && (graphics != sharedGraphics || unit != sharedUnit || window != sharedWindow)) {
            canvas = new Ui6Canvas(graphics, density);
            shared = canvas;
            sharedGraphics = graphics;
            sharedUnit = unit;
            sharedWindow = window;
        }
        if (!canvas.isEnabled()) {
            return;
        }

        int[] clip = SigmaFrame.clip();
        float[] transform = SigmaFrame.transform();
        boolean outer = !busy;
        busy = true;
        canvas.push();
        try {
            if (clip != null) {
                float px = canvas.unit();
                canvas.clip(clip[0] / px, clip[1] / px, (clip[2] - clip[0]) / px, (clip[3] - clip[1]) / px);
            }
            canvas.translate(transform[2], transform[3]);
            if (transform[0] != 1.0F) {
                canvas.scaleAbout(transform[0], 0.0F, 0.0F);
            }
            if (painter != null) {
                painter.accept(canvas);
            } else if (shape != null) {
                shape.paint(canvas, x, y, w, h, r, color);
            }
        } finally {
            canvas.pop();
            canvas.end();
            busy = !outer;
        }
    }
}
