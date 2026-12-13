package com.mentalfrostbyte.jello.module.impl.player.qol;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Borderless windowed fullscreen. 26.3's {@code Window} enters a borderless desktop-sized window whenever
 * "exclusive fullscreen" is off (always on Windows), so enabling this turns exclusive fullscreen off in the options
 * and goes fullscreen; disabling it leaves fullscreen again if this module entered it, and restores the option.
 */
public class BorderlessFullscreen extends Module {
    private boolean enteredFullscreen;
    private Boolean previousExclusive;

    public BorderlessFullscreen() {
        super(ModuleCategory.MISC, "BorderlessFullscreen", "Borderless windowed fullscreen");
    }

    @Override
    public void onEnable() {
        this.apply();
    }

    @Override
    public void onDisable() {
        if (mc.options == null) {
            return;
        }
        if (this.previousExclusive != null) {
            mc.options.exclusiveFullscreen().set(this.previousExclusive);
            this.previousExclusive = null;
        }
        if (this.enteredFullscreen) {
            this.enteredFullscreen = false;
            mc.options.fullscreen().set(false);
        }
    }

    /** After a config load, which sets the enabled flag without onEnable/onDisable. */
    @Override
    public void initialize() {
        super.initialize();
        if (this.isEnabled()) {
            this.apply();
        }
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        // Cheap per-tick re-check so a config load or an options change cannot leave exclusive mode on.
        if (mc.options != null && mc.options.exclusiveFullscreen().get() && mc.options.fullscreen().get()) {
            this.apply();
        }
    }

    private void apply() {
        if (mc.options == null || mc.getWindow() == null) {
            return;
        }
        if (mc.options.exclusiveFullscreen().get()) {
            if (this.previousExclusive == null) {
                this.previousExclusive = Boolean.TRUE;
            }
            mc.options.exclusiveFullscreen().set(false);
        }
        if (!mc.options.fullscreen().get()) {
            this.enteredFullscreen = true;
            mc.options.fullscreen().set(true);
        }
    }
}
