package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.world.FastBreak.
 */
@InDevelopment
public class FastBreak extends Module {
	public FastBreak() {
		super(ModuleCategory.WORLD, "FastBreak", "Break blocks faster");
	}
}
