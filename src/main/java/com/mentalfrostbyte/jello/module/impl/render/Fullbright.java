package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream render.Fullbright. Upstream set {@code gameSettings.gamma = 999}; 26.x clamps the gamma option to
 * 0..1, so LightmapRenderStateExtractorMixin instead gives the lightmap a full white night-vision term
 * ({@code nightVisionEffectIntensity = 1}, {@code nightVisionColor = WHITE}): the shader's
 * {@code max(ambient, nightVision * factor)} is then 1 everywhere. No effect is added to the player and the gamma
 * option is never touched, so nothing is left behind in options.txt.
 *
 * <p>"Type" keeps upstream's single mode so old configs load; upstream's other branch (adaptive gamma) was
 * unreachable.
 */
public class Fullbright extends Module {
    public Fullbright() {
        super(ModuleCategory.RENDER, "Fullbright", "Makes you see in the dark");
        this.registerSetting(new ModeSetting("Type", "Fullbright type", 0, "Normal"));
    }

    @Override
    public void onEnable() {
        VisualsHooks.fullbright = true;
    }

    @Override
    public void onDisable() {
        VisualsHooks.fullbright = false;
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
        // A config load enables modules without calling onEnable.
        VisualsHooks.fullbright = true;
    }
}
