package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M5's.
 * Upstream: module.impl.world.Weather.
 */
@InDevelopment
public class Weather extends Module {
	public Weather() {
		super(ModuleCategory.WORLD, "Weather", "Removes rain and changes the world's time");
		this.registerSetting(new BooleanSetting("Custom time", "Set the world time", true));
		this.registerSetting(new NumberSetting<>("Time", "Time to set the world to", 12000.0F, 0.0F, 24000.0F, 1.0F));
		this.registerSetting(new BooleanSetting("Disable rain", "Disable rain", true));
	}
}
