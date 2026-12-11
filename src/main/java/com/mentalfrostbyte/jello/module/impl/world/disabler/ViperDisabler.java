package com.mentalfrostbyte.jello.module.impl.world.disabler;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of Disabler): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.world.disabler.ViperDisabler.
 */
@InDevelopment
public class ViperDisabler extends Module {
	public ViperDisabler() {
		super(ModuleCategory.EXPLOIT, "Viper", "Disabler for ViperMC");
	}
}
