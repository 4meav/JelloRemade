package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.world.Timer.
 */
@InDevelopment
public class Timer extends Module {
	public Timer() {
		super(ModuleCategory.WORLD, "Timer", "Speeds up the world's timer");
		this.registerSetting(new NumberSetting<>("Timer", "Timer value", 0.1F, 0.1F, 10.0F, 0.1F));
	}
}
