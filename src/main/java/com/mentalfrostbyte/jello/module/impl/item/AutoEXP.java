package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub for a new P1 parity module (research 07 §B: new build). There is no upstream code, so no settings yet:
 * lane M3 designs them.
 */
@InDevelopment
public class AutoEXP extends Module {
	public AutoEXP() {
		super(ModuleCategory.ITEM, "AutoEXP", "Throws experience bottles to mend your armor");
	}
}
