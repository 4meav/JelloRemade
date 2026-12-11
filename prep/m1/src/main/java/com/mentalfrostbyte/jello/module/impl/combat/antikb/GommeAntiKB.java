package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;

/**
 * P2 stub: upstream's server-specific "Gomme" mode. Name, description and settings are kept so old configs load
 * and keep this mode selected; it cannot be enabled until it is ported and tested against that anticheat.
 */
@InDevelopment
public class GommeAntiKB extends Module {
    public GommeAntiKB() {
        super(ModuleCategory.COMBAT, "Gomme", "AntiKB for GommeHD");
        this.registerSetting(new NumberSetting<Float>("Delay", "Boost delay", 0.5F, 0.0F, 1.0F, 0.01F));
        this.registerSetting(new NumberSetting<Float>("Boost", "Boost strength", 0.1F, 0.05F, 0.25F, 0.01F));
    }
}
