package com.mentalfrostbyte.jello.module.impl.render.visx;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * CustomFOV (lane VISX): a world FOV beyond the options slider (10 to 170 degrees). Sets {@link VisualsHooks#baseFov},
 * which lane M5's CameraMixin uses in place of the FOV option; sprint/speed and fluid effects still apply on top and
 * Zoom divides the result. Off restores the option (-1).
 */
public class CustomFOV extends Module {
    private final NumberSetting<Float> fov;

    public CustomFOV() {
        super(ModuleCategory.RENDER, "CustomFOV", "Sets your field of view past the options limits");
        this.registerSetting(this.fov = new NumberSetting<>("FOV", "Field of view in degrees", 110.0F, 10.0F, 170.0F, 1.0F));
        this.fov.addObserver(changed -> {
            if (this.isEnabled()) {
                this.apply();
            }
        });
    }

    @Override
    public void onEnable() {
        this.apply();
    }

    @Override
    public void onDisable() {
        VisualsHooks.baseFov = -1.0F;
    }

    /** After a config load, which sets the enabled flag and values without onEnable/onDisable or observers. */
    @Override
    public void initialize() {
        super.initialize();
        if (this.isEnabled()) {
            this.onEnable();
        } else {
            this.onDisable();
        }
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        this.apply();
    }

    private void apply() {
        VisualsHooks.baseFov = this.fov.getCurrentValue();
    }
}
