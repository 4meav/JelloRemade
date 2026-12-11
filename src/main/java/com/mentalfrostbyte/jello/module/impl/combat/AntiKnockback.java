package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.combat.antikb.AACAntiKB;
import com.mentalfrostbyte.jello.module.impl.combat.antikb.BasicAntiKB;
import com.mentalfrostbyte.jello.module.impl.combat.antikb.DelayAntiKB;
import com.mentalfrostbyte.jello.module.impl.combat.antikb.GommeAntiKB;
import com.mentalfrostbyte.jello.module.impl.combat.antikb.GrimAntiKB;
import com.mentalfrostbyte.jello.module.impl.combat.antikb.LegitAntiKB;
import com.mentalfrostbyte.jello.module.impl.combat.antikb.MinemenAntiKB;
import com.mentalfrostbyte.jello.module.impl.combat.antikb.SpartanAntiKB;
import com.mentalfrostbyte.jello.module.impl.combat.antikb.VulcanAntiKB;
import com.mentalfrostbyte.jello.util.client.ClientMode;

/**
 * Velocity / anti-knockback. Name and mode order as upstream ("AntiKnockBack", shown as "AntiVelocity" in Classic).
 * Basic, Delay and Legit work; the server-specific modes (AAC, Spartan, Minemen, Gomme, Vulcan, Grim) are P2 stubs
 * that keep their settings so old configs still select them.
 */
// Ported; remove once lane A's event hooks and lane D's facade bodies are in and it is verified in game.
@InDevelopment
public class AntiKnockback extends ModuleWithModuleSettings {
    public AntiKnockback() {
        super(
                ModuleCategory.COMBAT,
                "AntiKnockBack",
                "Prevents you from taking knockback",
                new BasicAntiKB(),
                new AACAntiKB(),
                new DelayAntiKB(),
                new SpartanAntiKB(),
                new MinemenAntiKB(),
                new GommeAntiKB(),
                new VulcanAntiKB(),
                new LegitAntiKB(),
                new GrimAntiKB()
        );
    }

    @Override
    public String getFormattedName() {
        return Client.getInstance().clientMode != ClientMode.CLASSIC ? super.getFormattedName() : "AntiVelocity";
    }
}
