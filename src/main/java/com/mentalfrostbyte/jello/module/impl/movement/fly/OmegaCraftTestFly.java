package com.mentalfrostbyte.jello.module.impl.movement.fly;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of Fly): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.fly.OmegaCraftTestFly.
 */
@InDevelopment
public class OmegaCraftTestFly extends Module {
	public OmegaCraftTestFly() {
		super(ModuleCategory.MOVEMENT, "Test", "A fly for OmegaCraft");
	}
}
