package com.mentalfrostbyte.jello.module.impl.combat.pvp;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;

/** Recolors the red flash entities show when they take damage (read by {@code OverlayTextureMixin}). */
public class HitColor extends Module {
    /** Vanilla's hurt overlay: opaque-ish red, alpha 0xB2. */
    public static final int VANILLA_ARGB = 0xB2FF0000;

    public HitColor() {
        super(ModuleCategory.RENDER, "Hit Color", "Changes the color of the damage flash on entities");
        this.registerSetting(new ColorSetting("Color", "The flash color", 0xFFFF0000));
        this.registerSetting(new NumberSetting<Float>("Alpha", "How strong the flash is", 0.7F, 0.1F, 1.0F, 0.05F));
    }

    /** The overlay color to paint now: the chosen one while the module is on, vanilla's otherwise. */
    public static int overlayArgb() {
        HitColor module = Client.getInstance().getModule(HitColor.class);
        if (module == null || !module.isEnabled()) {
            return VANILLA_ARGB;
        }
        int alpha = Math.round(Math.max(0.0F, Math.min(1.0F, module.getNumberValueBySettingName("Alpha"))) * 255.0F);
        return alpha << 24 | module.parseSettingValueToIntBySettingName("Color") & 0xFFFFFF;
    }
}
