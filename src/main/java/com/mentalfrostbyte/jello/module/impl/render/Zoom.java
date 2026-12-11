package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.event.impl.game.action.EventMouse;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * New P0 parity module. CameraMixin divides {@code Camera.calculateFov} by {@link VisualsHooks#advanceZoom()},
 * which eases towards {@link VisualsHooks#zoomTarget} in real time; MouseHandlerMixin divides mouse turns by
 * the zoom when "Sensitivity scaling" is on. Bind it to a key and toggle it, like a spyglass.
 */
public class Zoom extends Module {
    private boolean savedSmoothCamera;
    private boolean changedSmoothCamera;
    /** False until the zoom level was applied: a config load enables modules without calling onEnable. */
    private boolean active;

    public Zoom() {
        super(ModuleCategory.RENDER, "Zoom", "Zooms in like a spyglass");
        this.registerSetting(new NumberSetting<Float>("Zoom", "How far to zoom in", 4.0F, 1.5F, 50.0F, 0.5F));
        this.registerSetting(new BooleanSetting("Scroll", "Scroll to change the zoom", true));
        this.registerSetting(new BooleanSetting("Smooth", "Ease into the zoom", true));
        this.registerSetting(new BooleanSetting("Sensitivity scaling", "Turn slower while zoomed in", true));
        this.registerSetting(new BooleanSetting("Cinematic", "Use the cinematic camera while zoomed in", false));

        for (Setting<?> setting : this.getSettingMap().values()) {
            setting.addObserver(changed -> {
                if (this.isEnabled()) {
                    this.apply(changed.getName().equals("Zoom"));
                }
            });
        }
    }

    @Override
    public void onEnable() {
        this.apply(true);
    }

    @Override
    public void onDisable() {
        this.active = false;
        VisualsHooks.setZoom(1.0F);
        if (this.changedSmoothCamera) {
            mc.options.smoothCamera = this.savedSmoothCamera;
            this.changedSmoothCamera = false;
        }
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
        // Config loads set values without notifying observers and enable without onEnable: re-read every tick.
        this.apply(!this.active);
    }

    @EventTarget
    public void onMouse(EventMouse event) {
        if (!this.getBooleanValueFromSettingName("Scroll") || mc.gui.screen() != null || event.getScroll() == 0.0) {
            return;
        }

        VisualsHooks.setZoom(VisualsHooks.zoomTarget * (event.getScroll() > 0.0 ? 1.25F : 0.8F));
        // Cancelled: the hotbar must not scroll while zooming (lane A skips vanilla's scroll handling).
        event.cancelled = true;
    }

    private void apply(boolean resetLevel) {
        if (resetLevel) {
            VisualsHooks.setZoom(this.getNumberValueBySettingName("Zoom"));
            this.active = true;
        }
        VisualsHooks.zoomSmooth = this.getBooleanValueFromSettingName("Smooth");
        VisualsHooks.zoomScaleSensitivity = this.getBooleanValueFromSettingName("Sensitivity scaling");

        boolean cinematic = this.getBooleanValueFromSettingName("Cinematic");
        if (cinematic && !this.changedSmoothCamera) {
            this.savedSmoothCamera = mc.options.smoothCamera;
            mc.options.smoothCamera = true;
            this.changedSmoothCamera = true;
        } else if (!cinematic && this.changedSmoothCamera) {
            mc.options.smoothCamera = this.savedSmoothCamera;
            this.changedSmoothCamera = false;
        }
    }
}
