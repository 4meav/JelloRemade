package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of AntiKnockback): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.antikb.LegitAntiKB.
 */
@InDevelopment
public class LegitAntiKB extends Module {
	public LegitAntiKB() {
		super(ModuleCategory.COMBAT, "Legit", "Use jump-reset mechanism to reduce velocity.");
	}
}
