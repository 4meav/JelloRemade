package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Speed): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.speed.AACSpeed.
 */
@InDevelopment
public class AACSpeed extends Module {
	public AACSpeed() {
		super(ModuleCategory.MOVEMENT, "AAC", "Speed for AAC");
		this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Basic", "Fast1", "Fast2"));
		this.registerSetting(new BooleanSetting("Fluid Fix", "Makes your jump fluid.", true));
		this.registerSetting(new BooleanSetting("Auto Jump", "Automatically jumps for you.", true));
	}
}
