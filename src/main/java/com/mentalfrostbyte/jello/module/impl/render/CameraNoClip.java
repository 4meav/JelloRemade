package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Upstream render.CameraNoClip (1.16 name, row and default state kept; "CameraTweaks" is a legacy name).
 *
 * <p>CameraMixin: while it is on, {@code Camera.getMaxZoom} returns the full distance without the block raycast.
 * "Distance" (new) replaces the third-person distance; its default, 4, is vanilla's {@code camera_distance}.
 */
public class CameraNoClip extends Module {
    public CameraNoClip() {
        super(ModuleCategory.RENDER, "CameraNoClip", "Camera clips through walls in F5");
        // Shipped as "CameraTweaks" for a few hours of Phase 1; its configs still load here.
        this.addLegacyName("CameraTweaks");
        this.registerSetting(new NumberSetting<Float>("Distance", "Third person camera distance", 4.0F, 1.0F, 20.0F, 0.5F));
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
        VisualsHooks.cameraNoClip = true;
        VisualsHooks.cameraDistance = this.getNumberValueBySettingName("Distance");
    }
}
