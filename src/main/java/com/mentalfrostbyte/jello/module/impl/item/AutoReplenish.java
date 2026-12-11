package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub for a new P0 parity module (research 07 §B: new build). There is no upstream code, so no settings yet:
 * lane M3 designs them.
 */
@InDevelopment
public class AutoReplenish extends Module {
	public AutoReplenish() {
		super(ModuleCategory.ITEM, "AutoReplenish", "Refills hotbar stacks from your inventory");
	}
}
