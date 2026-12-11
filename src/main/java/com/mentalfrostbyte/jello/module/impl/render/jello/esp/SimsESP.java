package com.mentalfrostbyte.jello.module.impl.render.jello.esp;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of ESP): name, category, description and settings from upstream; behaviour is lane M4's.
 * Upstream: module.impl.render.jello.esp.SimsESP.
 */
@InDevelopment
public class SimsESP extends Module {
	public SimsESP() {
		super(ModuleCategory.RENDER, "Sims", "You know what it is");
	}
}
