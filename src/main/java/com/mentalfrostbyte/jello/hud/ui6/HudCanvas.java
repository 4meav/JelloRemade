package com.mentalfrostbyte.jello.hud.ui6;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.hud.Ui6Hud;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.function.Consumer;

/**
 * UI 6 drawing from code that runs inside a Sigma frame (the HUD pass, the HUD editor's previews). The frame's current
 * transform is carried over, so the user's move and resize that a module pushed ({@code ModuleHudElement}), or that the
 * pass pushed for a registry element, apply here too. Inside {@link #draw} coordinates are UI 6 logical units of the same
 * space: a Sigma length divided by {@link #k()}.
 */
public final class HudCanvas {
    private HudCanvas() {
    }

    /** Sigma units (window pixels) per logical unit: 1 at 1920x1080 with GUI scale 2 or Auto. */
    public static float k() {
        return Ui6Hud.windowPxPerUnit();
    }

    /** A logical length in Sigma units, for {@code ModuleHudElement.track} and element sizes. */
    public static int sigma(float logical) {
        return Math.round(logical * k());
    }

    /** Runs {@code painter} on a canvas placed like the frame's current transform. Does nothing outside a frame. */
    public static void draw(Consumer<Ui6Canvas> painter) {
        GuiGraphicsExtractor graphics = SigmaFrame.graphics();
        if (graphics == null) {
            return;
        }

        SigmaFrame.flush();
        float[] transform = SigmaFrame.transform();
        float k = k();
        try (Ui6Canvas canvas = new Ui6Canvas(graphics)) {
            if (!canvas.isEnabled()) {
                return;
            }

            canvas.translate(transform[2] / k, transform[3] / k);
            if (transform[0] != 1.0F) {
                canvas.scaleAbout(transform[0], 0.0F, 0.0F);
            }
            painter.accept(canvas);
        }
    }
}
