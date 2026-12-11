package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.ElytraFly.
 */
@InDevelopment
public class ElytraFly extends Module {
	public ElytraFly() {
		super(ModuleCategory.MOVEMENT, "ElytraFly", "Better elytra flying");
		this.registerSetting(new BooleanSetting("NCP", "Bypass NCP", true));
	}
}
