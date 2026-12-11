package com.mentalfrostbyte.jello.module.impl.movement.fly;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of Fly): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.fly.BowFly.
 */
@InDevelopment
public class BowFly extends Module {
	public BowFly() {
		super(ModuleCategory.MOVEMENT, "Bow", "Fly for Bow");
	}
}
