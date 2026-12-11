package com.mentalfrostbyte.jello.module.impl.movement.step;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Step): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.step.SpiderStep.
 */
@InDevelopment
public class SpiderStep extends Module {
	public SpiderStep() {
		super(ModuleCategory.MOVEMENT, "Spider", "Step for Spider");
		this.registerSetting(new ModeSetting("Mode", "Mode", 0, "NCP", "AAC", "Gomme"));
	}
}
