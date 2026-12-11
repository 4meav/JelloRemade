package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;

/**
 * P2 stub: upstream's server-specific "AAC" mode. Name, description and settings are kept so old configs load
 * and keep this mode selected; it cannot be enabled until it is ported and tested against that anticheat.
 */
@InDevelopment
public class AACAntiKB extends Module {
    public AACAntiKB() {
        super(ModuleCategory.COMBAT, "AAC", "Places block underneath");
        this.registerSetting(new NumberSetting<Float>("Strength", "Boost strength", 0.7F, 0.0F, 1.0F, 0.01F));
    }
}
