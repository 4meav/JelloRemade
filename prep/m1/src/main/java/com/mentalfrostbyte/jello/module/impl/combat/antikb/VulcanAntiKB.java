package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * P2 stub: upstream's server-specific "Vulcan" mode. Name, description and settings are kept so old configs load
 * and keep this mode selected; it cannot be enabled until it is ported and tested against that anticheat.
 */
@InDevelopment
public class VulcanAntiKB extends Module {
    public VulcanAntiKB() {
        super(ModuleCategory.COMBAT, "Vulcan", "Tries to reduce your knockback.");
    }
}
