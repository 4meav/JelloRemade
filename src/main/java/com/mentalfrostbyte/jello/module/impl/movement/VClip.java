package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.VClip.
 */
@InDevelopment
public class VClip extends Module {
	public VClip() {
		super(ModuleCategory.MOVEMENT, "VClip", "Climp Walls like spiders!");
	}
}
