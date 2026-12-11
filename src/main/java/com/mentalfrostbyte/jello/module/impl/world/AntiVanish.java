package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.world.AntiVanish.
 */
@InDevelopment
public class AntiVanish extends Module {
	public AntiVanish() {
		super(ModuleCategory.WORLD, "AntiVanish", "Detects if there are vanished players");
	}
}
