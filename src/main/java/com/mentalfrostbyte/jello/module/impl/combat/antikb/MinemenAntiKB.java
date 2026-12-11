package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of AntiKnockback): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.antikb.MinemenAntiKB.
 */
@InDevelopment
public class MinemenAntiKB extends Module {
	public MinemenAntiKB() {
		super(ModuleCategory.COMBAT, "Minemen", "Minemen Club bypass");
	}
}
