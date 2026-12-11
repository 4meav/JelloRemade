package com.mentalfrostbyte.jello.module.impl.movement.phase;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of Phase): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.phase.VanillaPhase.
 */
@InDevelopment
public class VanillaPhase extends Module {
	public VanillaPhase() {
		super(ModuleCategory.MOVEMENT, "Vanilla", "Vanilla phase");
	}
}
