package com.mentalfrostbyte.jello.module.impl.movement.step;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Step): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.step.HypixelStep.
 */
@InDevelopment
public class HypixelStep extends Module {
	public HypixelStep() {
		super(ModuleCategory.MOVEMENT, "Hypixel", "Step for Hypixel");
		this.registerSetting(new NumberSetting<Float>("Maximum heigh", "Maximum heigh", 2.0F, 1.0F, 2.5F, 0.5F));
		this.registerSetting(new NumberSetting<Float>("Timer", "Timer speed", 0.1F, 0.0F, 1.0F, 0.01F));
	}
}
