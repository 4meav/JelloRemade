package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of AntiKnockback): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.antikb.BasicAntiKB.
 */
@InDevelopment
public class BasicAntiKB extends Module {
	public BasicAntiKB() {
		super(ModuleCategory.COMBAT, "Basic", "Places block underneath");
		this.registerSetting(new BooleanSetting("Explosions", "Cancels Explosions knockback", true));
		this.registerSetting(new NumberSetting<Float>("H-Multiplier", "Horizontal velocity multiplier", 0.0F, 0.0F, 1.0F, 0.01F));
		this.registerSetting(new NumberSetting<Float>("V-Multiplier", "Vertical velocity multiplier", 0.0F, 0.0F, 1.0F, 0.01F));
	}
}
