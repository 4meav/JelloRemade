package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.Strafe.
 */
@InDevelopment
public class Strafe extends Module {
	public Strafe() {
		super(ModuleCategory.MOVEMENT, "Strafe", "Strafe in mid air");
	}
}
