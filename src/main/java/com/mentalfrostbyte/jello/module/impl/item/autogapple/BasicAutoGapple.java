package com.mentalfrostbyte.jello.module.impl.item.autogapple;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of AutoGapple): name, category, description and settings from upstream; behaviour is lane M3's.
 * Upstream: module.impl.item.autogapple.BasicAutoGapple.
 */
@InDevelopment
public class BasicAutoGapple extends Module {
	public BasicAutoGapple() {
		super(ModuleCategory.PLAYER, "Basic", "Basic AutoGapple");
	}
}
