package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub for a new P0 parity module (research 07 §B: new build). There is no upstream code, so no settings yet:
 * lane M5 designs them.
 */
@InDevelopment
public class Zoom extends Module {
	public Zoom() {
		super(ModuleCategory.RENDER, "Zoom", "Zooms in like a spyglass");
	}
}
