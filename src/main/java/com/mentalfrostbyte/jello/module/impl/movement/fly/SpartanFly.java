package com.mentalfrostbyte.jello.module.impl.movement.fly;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Fly): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.fly.SpartanFly.
 */
@InDevelopment
public class SpartanFly extends Module {
	public SpartanFly() {
		super(ModuleCategory.MOVEMENT, "Spartan", "A fly for Spartan anticheat");
		this.registerSetting(new BooleanSetting("Ground Spoof", "Send on ground packets", true));
		this.registerSetting(new BooleanSetting("Fake Block", "Send on fake blockplacing packet", true));
	}
}
