package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Speed): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.speed.NCPSpeed.
 */
@InDevelopment
public class NCPSpeed extends Module {
	public NCPSpeed() {
		super(ModuleCategory.MOVEMENT, "NCP", "Speed for NCP");
		this.registerSetting(new BooleanSetting("Auto Jump", "Automatically jumps for you.", true));
	}
}
