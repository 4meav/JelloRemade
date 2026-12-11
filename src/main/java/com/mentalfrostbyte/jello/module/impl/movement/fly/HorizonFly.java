package com.mentalfrostbyte.jello.module.impl.movement.fly;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of Fly): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.fly.HorizonFly.
 */
@InDevelopment
public class HorizonFly extends Module {
	public HorizonFly() {
		super(ModuleCategory.MOVEMENT, "Horizon", "A fly for Horizon anticheat");
	}
}
