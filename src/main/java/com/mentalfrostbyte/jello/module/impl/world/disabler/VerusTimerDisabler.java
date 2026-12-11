package com.mentalfrostbyte.jello.module.impl.world.disabler;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of Disabler): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.world.disabler.VerusTimerDisabler.
 */
@InDevelopment
public class VerusTimerDisabler extends Module {
	public VerusTimerDisabler() {
		super(ModuleCategory.EXPLOIT, "VerusTimer", "Disable Verus timer checks.");
	}
}
