package com.mentalfrostbyte.jello.module.impl.movement.fly;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Fly): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.fly.ViperMCFly.
 */
@InDevelopment
public class ViperMCFly extends Module {
	public ViperMCFly() {
		super(ModuleCategory.MOVEMENT, "ViperMC", "A fly for ViperMC");
		this.registerSetting(new NumberSetting<Float>("Speed", "Fly speed", 4.0F, 0.2F, 6.0F, 0.1F));
	}
}
