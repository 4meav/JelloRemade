package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;

/**
 * P2 stub: upstream's server-specific "Spartan" mode. Name, description and settings are kept so old configs load
 * and keep this mode selected; it cannot be enabled until it is ported and tested against that anticheat.
 */
@InDevelopment
public class SpartanAntiKB extends Module {
    public SpartanAntiKB() {
        super(ModuleCategory.COMBAT, "Spartan", "AntiKB for spartan antichet");
        this.registerSetting(new NumberSetting<Float>("Ticks", "Ticks delay", 1.0F, 1.0F, 6.0F, 1.0F));
    }
}
