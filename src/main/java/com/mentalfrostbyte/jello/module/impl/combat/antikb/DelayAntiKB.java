package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of AntiKnockback): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.antikb.DelayAntiKB.
 */
@InDevelopment
public class DelayAntiKB extends Module {
	public DelayAntiKB() {
		super(ModuleCategory.COMBAT, "Delay", "For anticheats with \"good\" velocity checks");
		this.registerSetting(new NumberSetting<>("Delay", "Ticks delay", 7.0F, 1.0F, 20.0F, 1.0F));
		this.registerSetting(new NumberSetting<>("H-Multiplier", "Horizontal velocity multiplier", 0.0F, 0.0F, 1.0F, 0.01F));
		this.registerSetting(new NumberSetting<>("V-Multiplier", "Vertical velocity multiplier", 0.0F, 0.0F, 1.0F, 0.01F));
	}
}
