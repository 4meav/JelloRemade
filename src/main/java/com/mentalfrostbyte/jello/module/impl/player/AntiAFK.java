package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub for a new P1 parity module (research 07 §B: new build). There is no upstream code, so no settings yet:
 * lane M3 designs them.
 */
@InDevelopment
public class AntiAFK extends Module {
	public AntiAFK() {
		super(ModuleCategory.PLAYER, "AntiAFK", "Moves now and then so you are not kicked for being idle");
	}
}
