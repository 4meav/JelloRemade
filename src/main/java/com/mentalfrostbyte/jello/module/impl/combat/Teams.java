package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * A flag: while enabled, combat modules skip players that {@code CombatUtil.arePlayersOnSameTeam} reports as team
 * mates (KillAura's target filter, Aimbot, BowAimbot). Same as upstream; no settings.
 */
// Ported; remove once lane A's event hooks and lane D's facade bodies are in and it is verified in game.
@InDevelopment
public class Teams extends Module {
    public Teams() {
        super(ModuleCategory.COMBAT, "Teams", "Avoid combat module to target your team mates");
    }
}
