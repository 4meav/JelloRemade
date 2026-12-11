package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub for a new P1 parity module (research 07 §B: new build; hits become STASH waypoints (C6) with Goto). There is no upstream code, so no settings yet:
 * lane M7 designs them.
 */
@InDevelopment
public class StashFinder extends Module {
	public StashFinder() {
		super(ModuleCategory.WORLD, "StashFinder", "Finds chunks full of storage blocks and saves them as waypoints");
	}
}
