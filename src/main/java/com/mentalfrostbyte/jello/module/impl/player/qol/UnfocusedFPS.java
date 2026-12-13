package com.mentalfrostbyte.jello.module.impl.player.qol;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import org.jspecify.annotations.Nullable;

/**
 * Caps the frame rate while the window is unfocused or minimized (mixin.pvpqol.FramerateLimitTrackerMixin applies
 * it to the limit vanilla computes). Focusing the window again restores the normal limit immediately.
 */
public class UnfocusedFPS extends Module {
    public static final String UNFOCUSED = "Unfocused FPS";
    public static final String MINIMIZED = "Minimized FPS";

    public UnfocusedFPS() {
        super(ModuleCategory.MISC, "UnfocusedFPS", "Limits FPS while the game window is not focused");
        this.registerSetting(new NumberSetting<Integer>(UNFOCUSED, "FPS cap while the window is unfocused", 15, 1, 120, 1));
        this.registerSetting(new NumberSetting<Integer>(MINIMIZED, "FPS cap while the window is minimized", 5, 1, 60, 1));
    }

    public static @Nullable UnfocusedFPS active() {
        UnfocusedFPS module = Client.getInstance().getModule(UnfocusedFPS.class);
        return module != null && module.isEnabled() ? module : null;
    }

    /** The cap for the current window state, or {@code limit} unchanged while the window is focused. */
    public int cap(int limit, boolean iconified, boolean focused) {
        if (iconified) {
            return Math.min(limit, Math.round(this.getNumberValueBySettingName(MINIMIZED)));
        }
        if (!focused) {
            return Math.min(limit, Math.round(this.getNumberValueBySettingName(UNFOCUSED)));
        }
        return limit;
    }
}
