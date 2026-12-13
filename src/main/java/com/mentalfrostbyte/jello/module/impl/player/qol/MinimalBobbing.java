package com.mentalfrostbyte.jello.module.impl.player.qol;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import org.jspecify.annotations.Nullable;

/**
 * Keeps the hand's walking bob but scales the camera/world bob (mixin.pvpqol.GameRendererMixin). Strength 0 removes
 * it, 1 is vanilla. Does nothing while "View bobbing" is off in the options.
 */
public class MinimalBobbing extends Module {
    public static final String STRENGTH = "Strength";

    public MinimalBobbing() {
        super(ModuleCategory.RENDER, "MinimalBobbing", "Removes the camera bob but keeps the hand bob");
        this.registerSetting(new NumberSetting<Float>(STRENGTH, "How much of the camera bob remains", 0.0F, 0.0F, 1.0F, 0.05F));
    }

    public static @Nullable MinimalBobbing active() {
        MinimalBobbing module = Client.getInstance().getModule(MinimalBobbing.class);
        return module != null && module.isEnabled() ? module : null;
    }

    public float strength() {
        return this.getNumberValueBySettingName(STRENGTH);
    }
}
