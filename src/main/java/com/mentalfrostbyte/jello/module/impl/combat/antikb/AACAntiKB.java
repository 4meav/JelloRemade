package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of AntiKnockback): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.antikb.AACAntiKB.
 */
@InDevelopment
public class AACAntiKB extends Module {
	public AACAntiKB() {
		super(ModuleCategory.COMBAT, "AAC", "Places block underneath");
		this.registerSetting(new NumberSetting<>("Strength", "Boost strength", 0.7F, 0.0F, 1.0F, 0.01F));
	}
}
