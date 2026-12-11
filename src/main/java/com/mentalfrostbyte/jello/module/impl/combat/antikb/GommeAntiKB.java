package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of AntiKnockback): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.antikb.GommeAntiKB.
 */
@InDevelopment
public class GommeAntiKB extends Module {
	public GommeAntiKB() {
		super(ModuleCategory.COMBAT, "Gomme", "AntiKB for GommeHD");
		this.registerSetting(new NumberSetting<Float>("Delay", "Boost delay", 0.5F, 0.0F, 1.0F, 0.01F));
		this.registerSetting(new NumberSetting<Float>("Boost", "Boost strength", 0.1F, 0.05F, 0.25F, 0.01F));
	}
}
