package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.world.AntiCactus.
 */
@InDevelopment
public class AntiCactus extends Module {
	public AntiCactus() {
		super(ModuleCategory.WORLD, "AntiCactus", "Prevent you from taking damage from cactus");
		this.registerSetting(new BooleanSetting("Above", "Avoid damage above cactus also", true));
	}
}
