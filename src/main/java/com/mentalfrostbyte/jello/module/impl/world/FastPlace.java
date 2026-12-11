package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.world.FastPlace.
 */
@InDevelopment
public class FastPlace extends Module {
	public FastPlace() {
		super(ModuleCategory.WORLD, "FastPlace", "Allows you to place blocks faster");
		this.registerSetting(new BooleanSetting("Reduce Delay", "Makes block placement faster, but not too much!", true));
	}
}
