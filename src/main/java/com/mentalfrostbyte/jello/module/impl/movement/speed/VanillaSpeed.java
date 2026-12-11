package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Speed): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.speed.VanillaSpeed.
 */
@InDevelopment
public class VanillaSpeed extends Module {
	public VanillaSpeed() {
		super(ModuleCategory.MOVEMENT, "Vanilla", "Vanilla speed");
		this.registerSetting(new BooleanSetting("AutoJump","AutoJumps",false));
		this.registerSetting(new NumberSetting("Speed", "Speed value", 4.0F, 1.0F, 10.0F, 0.1F));
	}
}
