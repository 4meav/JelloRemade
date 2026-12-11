package com.mentalfrostbyte.jello.module.impl.movement.highjump;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of HighJump): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.highjump.HypixelHighJump.
 */
@InDevelopment
public class HypixelHighJump extends Module {
	public HypixelHighJump() {
		super(ModuleCategory.MOVEMENT, "Hypixel", "Highjump for Hypixel");
		this.registerSetting(new NumberSetting<Float>("Motion", "Highjump motion", 0.75F, 0.42F, 5.0F, 0.05F));
	}
}
