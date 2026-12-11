package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of Speed): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.speed.HypixelNewSpeed.
 */
@InDevelopment
public class HypixelNewSpeed extends Module {
	public HypixelNewSpeed() {
		super(ModuleCategory.MOVEMENT, "HypixelNew", "Speed for Hypixel");
	}
}
