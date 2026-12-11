package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Speed): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.speed.BoostSpeed.
 */
@InDevelopment
public class BoostSpeed extends Module {
	public BoostSpeed() {
		super(ModuleCategory.MOVEMENT, "Boost", "Boost Speed");
		this.registerSetting(new BooleanSetting("Auto Jump", "Automatically jumps for you.", true));
		this.registerSetting(new SubOptionSetting(
			"Ignore Slowdowns",
			"Ignore slowdowns like sneaking, not sprinting, or being in water",
			true, new BooleanSetting("Assume Sprinting", "Assume you are sprinting (broken with TargetStrafe)", false), new BooleanSetting("Ignore Sneaking", "Ignore sneaking", true), new BooleanSetting("Ignore In Water", "Ignore being in water", true)
			));
		this.registerSetting(new NumberSetting<>("Boost After Ticks", "Boost after ticks since last boost", 15f, 1f, 40f, 1f));
		this.registerSetting(new NumberSetting<>("Boost Speed", "Boost speed", 1.5f, 1f, 10f, 0.01f));
		this.registerSetting(new NumberSetting<>("Normal Speed", "Normal speed", 1.2f, 1f, 10f, 0.01f));
	}
}
