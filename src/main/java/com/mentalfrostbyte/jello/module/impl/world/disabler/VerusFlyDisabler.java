package com.mentalfrostbyte.jello.module.impl.world.disabler;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of Disabler): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.world.disabler.VerusFlyDisabler.
 */
@InDevelopment
public class VerusFlyDisabler extends Module {
	public VerusFlyDisabler() {
		super(ModuleCategory.EXPLOIT, "Verus Fly", "Disable Verus fly checks.");
	}
}
