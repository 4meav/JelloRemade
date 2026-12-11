package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.movement.step.AACStep;
import com.mentalfrostbyte.jello.module.impl.movement.step.HypixelStep;
import com.mentalfrostbyte.jello.module.impl.movement.step.NCPStep;
import com.mentalfrostbyte.jello.module.impl.movement.step.SpiderStep;
import com.mentalfrostbyte.jello.module.impl.movement.step.VanillaStep;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.Step.
 */
@InDevelopment
public class Step extends ModuleWithModuleSettings {
	public Step() {
		super(ModuleCategory.MOVEMENT, "Step", "Allows you to step up more than 0.5 block", new VanillaStep(), new HypixelStep(), new NCPStep(), new AACStep(), new SpiderStep());
	}
}
