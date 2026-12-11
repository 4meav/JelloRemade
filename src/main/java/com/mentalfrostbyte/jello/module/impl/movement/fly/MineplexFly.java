package com.mentalfrostbyte.jello.module.impl.movement.fly;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Fly): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.fly.MineplexFly.
 */
@InDevelopment
public class MineplexFly extends Module {
	public MineplexFly() {
		super(ModuleCategory.MOVEMENT, "Mineplex", "Mineplex fly/longjump");
		this.registerSetting(new NumberSetting<>("Boost", "Boost value", 4.0F, 1.0F, 8.0F, 0.01F));
		this.registerSetting(new BooleanSetting("Fake", "Simulate a real fly", false));
	}
}
