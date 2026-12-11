package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of AntiKnockback): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.antikb.SpartanAntiKB.
 */
@InDevelopment
public class SpartanAntiKB extends Module {
	public SpartanAntiKB() {
		super(ModuleCategory.COMBAT, "Spartan", "AntiKB for spartan antichet");
		this.registerSetting(new NumberSetting<Float>("Ticks", "Ticks delay", 1.0F, 1.0F, 6.0F, 1.0F));
	}
}
