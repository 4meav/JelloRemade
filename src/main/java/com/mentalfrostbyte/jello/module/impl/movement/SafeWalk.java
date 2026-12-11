package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.SafeWalk.
 */
@InDevelopment
public class SafeWalk extends Module {
	public SafeWalk() {
		super(ModuleCategory.MOVEMENT, "SafeWalk", "Doesn't let you run off edges");
	}
}
