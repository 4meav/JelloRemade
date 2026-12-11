package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M3's.
 * Upstream: module.impl.misc.AntiLevitation.
 */
@InDevelopment
public class AntiLevitation extends Module {
	public AntiLevitation() {
		super(ModuleCategory.MISC, "AntiLevitation", "Removes levitation effects");
	}
}
