package com.mentalfrostbyte.jello.module.impl.combat.wtap;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of WTap): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.wtap.LegitWTap.
 */
@InDevelopment
public class LegitWTap extends Module {
	public LegitWTap() {
		super(ModuleCategory.COMBAT, "Legit", "Increase the knockback you give to players");
	}
}
