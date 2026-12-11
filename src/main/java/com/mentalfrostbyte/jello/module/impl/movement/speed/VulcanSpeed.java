package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of Speed): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.speed.VulcanSpeed.
 */
@InDevelopment
public class VulcanSpeed extends Module {
	public VulcanSpeed() {
		super(ModuleCategory.MOVEMENT, "Vulcan", "Vulcan speed");
	}
}
