package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub for a new P1 parity module (research 07 §B: new build, reusing the Jello blur pass). There is no upstream code, so no settings yet:
 * lane M5 designs them.
 */
@InDevelopment
public class Blur extends Module {
	public Blur() {
		super(ModuleCategory.RENDER, "Blur", "Blurs the background behind screens");
	}
}
