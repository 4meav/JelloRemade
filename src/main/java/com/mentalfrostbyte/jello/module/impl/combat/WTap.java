package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.combat.wtap.LegitWTap;
import com.mentalfrostbyte.jello.module.impl.combat.wtap.NormalWTap;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.WTap.
 */
@InDevelopment
public class WTap extends ModuleWithModuleSettings {
	public WTap() {
		super(ModuleCategory.COMBAT, "WTap", "Increase the knockback you give to players", new NormalWTap(), new LegitWTap());
	}
}
