package com.mentalfrostbyte.jello.module.impl.world.disabler;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Disabler): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.world.disabler.MinibloxDisabler.
 */
@InDevelopment
public class MinibloxDisabler extends Module {
	public MinibloxDisabler() {
		super(ModuleCategory.EXPLOIT, "Miniblox", "Disabler for Miniblox. (not the prediction ac)");
		this.registerSetting(new BooleanSetting(
			"Floating Kick Bypass",
			"Sets onGround to true after a specified amount of ticks",
			true
			));
		this.registerSetting(new NumberSetting<>(
			"Floating Kick Bypass Delay",
			"Ticks off ground before we spoof our ground value",
			20,
			5, 20,
			1
			));
	}
}
