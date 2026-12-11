package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.FastLadder.
 */
@InDevelopment
public class FastLadder extends Module {
	public FastLadder() {
		super(ModuleCategory.MOVEMENT, "FastLadder", "Allows you to climp ladders faster");
		this.registerSetting(new NumberSetting<Float>("Motion", "Climbing motion", 0.35F, 0.2F, 1.0F, 0.05F));
		this.registerSetting(new ModeSetting("Down mode", "The way you will go down on ladders", 0, "None", "OnSneak", "Always"));
	}
}
