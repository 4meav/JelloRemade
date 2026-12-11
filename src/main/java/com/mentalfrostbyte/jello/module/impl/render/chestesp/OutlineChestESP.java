package com.mentalfrostbyte.jello.module.impl.render.chestesp;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of ChestESP): name, category, description and settings from upstream; behaviour is lane M4's.
 * Upstream: module.impl.render.chestesp.OutlineChestESP.
 */
@InDevelopment
public class OutlineChestESP extends Module {
	public OutlineChestESP() {
		super(ModuleCategory.RENDER, "Outline", "Draws a line arround chests");
	}
}
