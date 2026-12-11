package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of AntiKnockback): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.antikb.GrimAntiKB.
 */
@InDevelopment
public class GrimAntiKB extends Module {
	public GrimAntiKB() {
		super(ModuleCategory.COMBAT, "Grim", "Epic prediction bypass 2025 dont let stormingmoon code again");
	}
}
