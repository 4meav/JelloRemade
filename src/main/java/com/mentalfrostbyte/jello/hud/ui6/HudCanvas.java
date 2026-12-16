package com.mentalfrostbyte.jello.hud.ui6;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.hud.Ui6Hud;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.function.Consumer;

/**
 * UI 6 drawing from code that runs inside a Sigma frame (the HUD pass, the HUD editor's previews). The frame's current
 * transform is carried over, so the user's move and resize that a module pushed ({@code ModuleHudElement}), or that the
 * pass pushed for a registry element, apply here too.
 *
 * <p>Inside {@link #draw} one unit is one Sigma unit, a window pixel, whatever the GUI scale: the HUD keeps its size and
 * layout, and ported elements stack with the old ones. So {@code ModuleHudElement.track} and element sizes take the same
 * numbers the drawing does. Screens are different: they use UI 6 logical units, which follow the GUI scale.
 */
public final class HudCanvas {
    private HudCanvas() {
    }

    /** Runs {@code painter} on a canvas placed like the frame's current transform. Does nothing outside a frame. */
    public static void draw(Consumer<Ui6Canvas> painter) {
        GuiGraphicsExtractor graphics = SigmaFrame.graphics();
        if (graphics == null) {
            return;
        }

        SigmaFrame.flush();
        float[] transform = SigmaFrame.transform();
        // The density that makes a canvas unit a window pixel (1 at 1920x1080 with GUI scale 2 or Auto).
        try (Ui6Canvas canvas = new Ui6Canvas(graphics, 1.0F / Ui6Hud.windowPxPerUnit())) {
            if (!canvas.isEnabled()) {
                return;
            }

            canvas.translate(transform[2], transform[3]);
            if (transform[0] != 1.0F) {
                canvas.scaleAbout(transform[0], 0.0F, 0.0F);
            }
            painter.accept(canvas);
        }
    }
}
