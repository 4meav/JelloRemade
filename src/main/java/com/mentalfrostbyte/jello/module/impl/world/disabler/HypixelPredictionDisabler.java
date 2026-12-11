package com.mentalfrostbyte.jello.module.impl.world.disabler;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Disabler): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.world.disabler.HypixelPredictionDisabler.
 */
@InDevelopment
public class HypixelPredictionDisabler extends Module {
	public HypixelPredictionDisabler() {
		super(ModuleCategory.EXPLOIT, "Hypixel Prediction", "Disables some checks for Hypixel's Prediction anti-cheat (untested)");
		this.registerSetting(new BooleanSetting("Motion", "Motion check disabler", true));
		this.registerSetting(new BooleanSetting("InvMove", "Inventory move check disabler", true));
	}
}
