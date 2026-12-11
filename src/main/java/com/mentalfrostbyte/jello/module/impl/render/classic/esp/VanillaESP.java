package com.mentalfrostbyte.jello.module.impl.render.classic.esp;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of ESP): name, category, description and settings from upstream; behaviour is lane M4's.
 * Upstream: module.impl.render.classic.esp.VanillaESP.
 */
@InDevelopment
public class VanillaESP extends Module {
	public VanillaESP() {
		super(ModuleCategory.RENDER, "Vanilla", "Draws a line arround players");
	}
}
