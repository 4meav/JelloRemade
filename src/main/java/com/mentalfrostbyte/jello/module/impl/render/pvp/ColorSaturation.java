package com.mentalfrostbyte.jello.module.impl.render.pvp;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import org.jspecify.annotations.Nullable;

/**
 * Color Saturation (PvP visuals, cosmetic only): a full-screen saturation and contrast adjustment of the world frame
 * ({@link PvpPostProcess}). It changes how colors look, not what is visible.
 */
public class ColorSaturation extends Module {
    /** The module while it is on, for the post pass. */
    public static volatile @Nullable ColorSaturation active;

    private final NumberSetting<Float> saturation;
    private final NumberSetting<Float> contrast;

    public ColorSaturation() {
        super(ModuleCategory.RENDER, "Color Saturation", "Adjusts the saturation and contrast of the screen");
        this.registerSetting(this.saturation = new NumberSetting<Float>("Saturation", "1 is normal, 0 is grey", 1.3F, 0.0F, 2.0F, 0.05F));
        this.registerSetting(this.contrast = new NumberSetting<Float>("Contrast", "1 is normal", 1.0F, 0.5F, 1.5F, 0.05F));
    }

    public float saturation() {
        return this.saturation.getCurrentValue();
    }

    public float contrast() {
        return this.contrast.getCurrentValue();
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
}
