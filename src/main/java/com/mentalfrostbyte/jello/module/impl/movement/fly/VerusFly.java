package com.mentalfrostbyte.jello.module.impl.movement.fly;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Fly): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.fly.VerusFly.
 */
@InDevelopment
public class VerusFly extends Module {
	public VerusFly() {
		super(ModuleCategory.MOVEMENT, "Verus", "A fly for Verus");
		this.registerSetting(new ModeSetting(
			"Mode",
			"Mode",
			0,
			"Glide", "Fast"
			));
	}
}
