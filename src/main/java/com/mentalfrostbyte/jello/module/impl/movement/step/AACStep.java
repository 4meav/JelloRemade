package com.mentalfrostbyte.jello.module.impl.movement.step;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of Step): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.step.AACStep.
 */
@InDevelopment
public class AACStep extends Module {
	public AACStep() {
		super(ModuleCategory.MOVEMENT, "AAC", "Step for AAC");
	}
}
