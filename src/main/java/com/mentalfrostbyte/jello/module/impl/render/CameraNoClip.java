package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Upstream render.CameraNoClip, renamed CameraTweaks (MIGRATION_PLAN §6, M5). The class keeps its name so lane D's
 * registry needs no edit; the display name changes and the old one is a legacy name (F1 CR-1), so old configs and
 * keybinds still load.
 *
 * <p>CameraMixin: "No clip" makes {@code Camera.getMaxZoom} return the full distance without the block raycast;
 * "Distance" replaces the third-person distance (vanilla: the {@code camera_distance} attribute, 4 by default).
 */
public class CameraNoClip extends Module {
    public CameraNoClip() {
        super(ModuleCategory.RENDER, "CameraTweaks", "Camera clips through walls in F5");
        this.addLegacyName("CameraNoClip");
        this.registerSetting(new BooleanSetting("No clip", "The third person camera goes through blocks", true));
        this.registerSetting(new NumberSetting<Float>("Distance", "Third person camera distance", 4.0F, 1.0F, 20.0F, 0.5F));
        this.getSettingMap().get("No clip").addObserver(setting -> this.applyIfEnabled());
        this.getSettingMap().get("Distance").addObserver(setting -> this.applyIfEnabled());
    }

    @Override
    public void onEnable() {
        this.apply();
    }

    @Override
    public void onDisable() {
        VisualsHooks.cameraNoClip = false;
        VisualsHooks.cameraDistance = -1.0F;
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

    private void applyIfEnabled() {
        if (this.isEnabled()) {
            this.apply();
        }
    }

    private void apply() {
        VisualsHooks.cameraNoClip = this.getBooleanValueFromSettingName("No clip");
        VisualsHooks.cameraDistance = this.getNumberValueBySettingName("Distance");
    }
}
