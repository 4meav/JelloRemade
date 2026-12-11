package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.world.CakeEater.
 */
@InDevelopment
public class CakeEater extends Module {
	public CakeEater() {
		super(ModuleCategory.WORLD, "CakeEater", "Automatically eats cake");
		this.registerSetting(new BooleanSetting("No Swing", "Removes the swing animation.", true));
		this.registerSetting(new BooleanSetting("Mineplex", "Mineplex mode.", true));
	}
}
