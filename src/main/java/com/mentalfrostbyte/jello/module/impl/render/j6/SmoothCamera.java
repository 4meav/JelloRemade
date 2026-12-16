package com.mentalfrostbyte.jello.module.impl.render.j6;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import org.jspecify.annotations.Nullable;

/**
 * SmoothCamera (render wave, no upstream code): vanilla's cinematic camera while the module is on, with a speed.
 * The game's Cinematic Camera option is not touched (Zoom saves and restores it), so turning this off leaves the option
 * as it was.
 * <p>Hook ({@code mixin.j6render.MouseHandlerSmoothCameraMixin}): {@code MouseHandler.turnPlayer} reads the option as
 * on, and each {@code SmoothDouble} step's time is scaled by {@link #speed}: higher catches up with the mouse sooner.
 */
public class SmoothCamera extends Module {
    /** The module while it is on, for the mixin. */
    public static volatile @Nullable SmoothCamera active;

    private final NumberSetting<Float> speed;

    public SmoothCamera() {
        super(ModuleCategory.RENDER, "SmoothCamera", "Smooths the camera's turns, like a film camera");
        this.registerSetting(this.speed = new NumberSetting<>("Speed", "How quickly the camera catches up with the mouse", 1.0F, 0.2F, 3.0F, 0.05F));
    }

    @Override
    public void onEnable() {
        active = this;
    }

    @Override
    public void onDisable() {
        active = null;
    }

    /** After a config load, which sets the enabled flag without onEnable/onDisable. */
    @Override
    public void initialize() {
        super.initialize();
        active = this.isEnabled() ? this : null;
    }

    public static boolean on() {
        SmoothCamera module = active;
        return module != null && module.isEnabled();
    }

    /** The multiplier for a smoothing step's time: 1 is vanilla's cinematic camera. */
    public static double speed() {
        SmoothCamera module = active;
        return module != null && module.isEnabled() ? module.speed.getCurrentValue() : 1.0;
    }
}
