package com.mentalfrostbyte.jello.module.impl.render.pvp;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import org.jspecify.annotations.Nullable;

/**
 * Motion Blur (PvP visuals, cosmetic only): the world frame is blended with the previous frame in proportion to how
 * fast the camera turns and moves, so a still view stays sharp. The effect is {@link PvpPostProcess}.
 */
public class MotionBlur extends Module {
    /** The module while it is on, for the post pass. */
    public static volatile @Nullable MotionBlur active;

    private final NumberSetting<Float> strength;

    public MotionBlur() {
        super(ModuleCategory.RENDER, "Motion Blur", "Blurs the screen while the camera moves");
        this.registerSetting(this.strength = new NumberSetting<Float>("Strength", "How strong the blur is", 0.5F, 0.05F, 1.0F, 0.05F));
    }

    public float strength() {
        return this.strength.getCurrentValue();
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
