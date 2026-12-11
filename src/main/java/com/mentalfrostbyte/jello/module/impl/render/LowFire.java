package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M5's.
 * Upstream: module.impl.render.LowFire.
 */
@InDevelopment
public class LowFire extends Module {
	public LowFire() {
		super(ModuleCategory.RENDER, "LowFire", "Makes the fire transparent when you're burning");
	}
}
