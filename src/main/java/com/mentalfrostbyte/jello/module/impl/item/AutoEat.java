package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub for a new P0 parity module (research 07 §B: new build: food scoring, pause Baritone while eating). There is no upstream code, so no settings yet:
 * lane M3 designs them.
 */
@InDevelopment
public class AutoEat extends Module {
	public AutoEat() {
		super(ModuleCategory.ITEM, "AutoEat", "Eats the best food when you get hungry");
	}
}
