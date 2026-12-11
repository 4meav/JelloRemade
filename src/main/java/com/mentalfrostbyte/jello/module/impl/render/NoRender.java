package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub for a new P0 parity module (research 07 §B: merges AntiBlind, NoHurtCam, LowFire and NoServerInfo (FPSBooster is dropped)). There is no upstream code, so no settings yet:
 * lane M5 designs them.
 */
@InDevelopment
public class NoRender extends Module {
	public NoRender() {
		super(ModuleCategory.RENDER, "NoRender", "Hides overlays and effects that get in the way");
	}
}
