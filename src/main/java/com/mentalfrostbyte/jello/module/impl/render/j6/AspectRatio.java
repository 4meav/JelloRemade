package com.mentalfrostbyte.jello.module.impl.render.j6;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import org.jspecify.annotations.Nullable;

/**
 * AspectRatio (render wave, no upstream code): "stretched resolution". The level is projected for another screen shape
 * and stretched to fill the window: 4:3 on a 16:9 screen makes everything wider, as competitive players use it. The
 * HUD, screens and the held item stay as they are.
 * <p>Hooks ({@code mixin.j6render.CameraAspectRatioMixin}): the camera's perspective gets the chosen width for its
 * height, and the culling frustum is never narrower than the view, so nothing at the edges is culled away.
 */
public class AspectRatio extends Module {
    private static final String CUSTOM = "Custom";
    private static final String[] RATIOS = {"4:3", "5:4", "16:10", "16:9", "21:9", "1:1", CUSTOM};
    private static final float[] VALUES = {4.0F / 3.0F, 5.0F / 4.0F, 16.0F / 10.0F, 16.0F / 9.0F, 21.0F / 9.0F, 1.0F};

    /** The module while it is on, for the mixin. */
    public static volatile @Nullable AspectRatio active;

    private final ModeSetting ratio;
    private final NumberSetting<Float> custom;

    public AspectRatio() {
        super(ModuleCategory.RENDER, "AspectRatio", "Stretches the world to another screen shape");
        this.registerSetting(this.ratio = new ModeSetting("Ratio", "The screen shape the world is drawn for", 0, RATIOS));
        this.registerSetting(this.custom = new NumberSetting<>("Custom ratio", "Width divided by height", 1.33F, 0.5F, 3.0F, 0.01F));
        this.custom.setHidden(() -> !CUSTOM.equals(this.ratio.getCurrentValue()));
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

    /** Width over height the level is drawn for, or 0 when the module is off. */
    public static float ratio() {
        AspectRatio module = active;
        if (module == null || !module.isEnabled()) {
            return 0.0F;
        }

        int index = module.ratio.getModeIndex();
        float value = index >= 0 && index < VALUES.length ? VALUES[index] : module.custom.getCurrentValue();
        return Math.clamp(value, 0.25F, 8.0F);
    }
}
