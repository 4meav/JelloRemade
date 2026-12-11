package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Speed): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.speed.VerusSpeed.
 */
@InDevelopment
public class VerusSpeed extends Module {
	public VerusSpeed() {
		super(ModuleCategory.MOVEMENT, "Verus", "Speed for Verus.");
		this.registerSetting(new ModeSetting(
			"Mode", "Mode",0,
			"Basic", "Low",
			"Ground", "Glide"
			));
		this.registerSetting(new BooleanSetting("Damage boost", "Boost on damage", false));
		this.registerSetting(new NumberSetting<>(
			"Damage boost time",
			"How long in seconds to boost after damage?",
			3,
			0.05F,
			11F,
			0.5F
			));
		this.registerSetting(new BooleanSetting(
			"Timer",
			"Use timer (requires Verus Timer disabler to bypass)",
			false
			));
		this.registerSetting(new NumberSetting<>(
			"Timer Speed",
			"Timer speed",
			1.0f,
			0.1f,
			10f,
			0.1f
			));
	}
}
