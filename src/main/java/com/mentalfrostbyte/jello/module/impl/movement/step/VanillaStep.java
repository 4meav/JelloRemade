package com.mentalfrostbyte.jello.module.impl.movement.step;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Step): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.step.VanillaStep.
 */
@InDevelopment
public class VanillaStep extends Module {
	public VanillaStep() {
		super(ModuleCategory.MOVEMENT, "Vanilla", "Step for Vanilla");
		this.registerSetting(new NumberSetting<>("Maximum heigh", "Maximum heigh", 2.0F, 1.0F, 10.0F, 0.5F));
	}
}
