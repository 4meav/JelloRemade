package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * P2 stub: upstream's server-specific "Grim" mode. Name, description and settings are kept so old configs load
 * and keep this mode selected; it cannot be enabled until it is ported and tested against that anticheat.
 */
@InDevelopment
public class GrimAntiKB extends Module {
    public GrimAntiKB() {
        super(ModuleCategory.COMBAT, "Grim", "Epic prediction bypass 2025 dont let stormingmoon code again");
    }
}
