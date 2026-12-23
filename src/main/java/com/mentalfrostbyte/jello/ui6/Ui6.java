package com.mentalfrostbyte.jello.ui6;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Backdrop;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6WorldShot;
import com.mentalfrostbyte.jello.ui6.hud.Ui6Hud;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toasts;

/**
 * Entry point of Jello UI 6, the vector, GUI-scale-aware UI engine that sits next to the old Jello UI. See
 * {@code docs/jello6/UI_ENGINE.md}.
 *
 * <p>Nothing here draws by itself: screens and HUD elements make a {@code Ui6Canvas} and draw. {@link #init()} only wires the
 * two things the engine needs from the client: the HUD proof element and the capture of the blurred backdrop for glass.
 */
public final class Ui6 {
    private static boolean initialized;

    private Ui6() {
    }

    /** Registers the HUD proof element and the glass backdrop capture. Idempotent. */
    public static void init() {
        if (initialized) {
            return;
        }

        initialized = true;
        Ui6Hud.register();
        Ui6Toasts.register();
        // End of every world pass, while glass has asked for a backdrop recently: blur a copy of the world for it.
        SigmaFrame.addWorldPassListener(() -> {
            if (Ui6Backdrop.wanted()) {
                SigmaFrame.afterWorldPass(Ui6Backdrop::capture);
            }

            if (Ui6WorldShot.wanted()) {
                SigmaFrame.afterWorldPass(Ui6WorldShot::capture);
            }
        });
    }
}
