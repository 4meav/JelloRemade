package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * P2 stub: upstream's server-specific "Minemen" mode. Name, description and settings are kept so old configs load
 * and keep this mode selected; it cannot be enabled until it is ported and tested against that anticheat.
 */
@InDevelopment
public class MinemenAntiKB extends Module {
    public MinemenAntiKB() {
        super(ModuleCategory.COMBAT, "Minemen", "Minemen Club bypass");
    }
}
