package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of AntiKnockback): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.antikb.VulcanAntiKB.
 */
@InDevelopment
public class VulcanAntiKB extends Module {
	public VulcanAntiKB() {
		super(ModuleCategory.COMBAT, "Vulcan", "Tries to reduce your knockback.");
	}
}
