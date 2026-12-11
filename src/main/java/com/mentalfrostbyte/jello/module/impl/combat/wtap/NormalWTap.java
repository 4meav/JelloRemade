package com.mentalfrostbyte.jello.module.impl.combat.wtap;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of WTap): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.wtap.NormalWTap.
 */
@InDevelopment
public class NormalWTap extends Module {
	public NormalWTap() {
		super(ModuleCategory.COMBAT, "Normal", "Increase the knockback you give to players");
	}
}
