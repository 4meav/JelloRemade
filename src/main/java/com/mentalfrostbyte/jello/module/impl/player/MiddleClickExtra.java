package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub for a new P1 parity module (research 07 §B: new build: pearl, XP, add friend, add waypoint (C6)). There is no upstream code, so no settings yet:
 * lane M3 designs them.
 */
@InDevelopment
public class MiddleClickExtra extends Module {
	public MiddleClickExtra() {
		super(ModuleCategory.PLAYER, "MiddleClickExtra", "Middle click to throw a pearl, add a friend or add a waypoint");
	}
}
