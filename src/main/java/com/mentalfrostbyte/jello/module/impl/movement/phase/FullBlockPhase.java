package com.mentalfrostbyte.jello.module.impl.movement.phase;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of Phase): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.phase.FullBlockPhase.
 */
@InDevelopment
public class FullBlockPhase extends Module {
	public FullBlockPhase() {
		super(ModuleCategory.MOVEMENT, "FullBlock", "Basic phase");
	}
}
