package com.mentalfrostbyte.jello.module.impl.movement.fly;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of Fly): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.fly.Cubecraft2Fly.
 */
@InDevelopment
public class Cubecraft2Fly extends Module {
	public Cubecraft2Fly() {
		super(ModuleCategory.MOVEMENT, "Cubecraft2", "A fly for 1.9+ cubecraft");
	}
}
