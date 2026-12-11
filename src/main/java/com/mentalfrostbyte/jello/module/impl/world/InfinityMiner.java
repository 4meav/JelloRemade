package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub for a new P1 parity module (research 07 §B: new build on PathingService (C5)). There is no upstream code, so no settings yet:
 * lane M7 designs them.
 */
@InDevelopment
public class InfinityMiner extends Module {
	public InfinityMiner() {
		super(ModuleCategory.WORLD, "InfinityMiner", "Mines the ores you pick, forever");
	}
}
