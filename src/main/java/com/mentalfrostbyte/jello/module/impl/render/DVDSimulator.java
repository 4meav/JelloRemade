package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M6's.
 * Upstream: module.impl.render.DVDSimulator.
 */
@InDevelopment
public class DVDSimulator extends Module {
	public DVDSimulator() {
		super(ModuleCategory.RENDER, "DVD Simulator", "wtf");
	}
}
