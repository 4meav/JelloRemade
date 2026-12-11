package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub for a new P1 parity module (research 07 §B: new build). There is no upstream code, so no settings yet:
 * lane M3 designs them.
 */
@InDevelopment
public class ChestSwap extends Module {
	public ChestSwap() {
		super(ModuleCategory.ITEM, "ChestSwap", "Swaps between your chestplate and an elytra");
	}
}
