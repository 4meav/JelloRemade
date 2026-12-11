package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.misc.Unstuck.
 */
@InDevelopment
public class Unstuck extends Module {
	public Unstuck() {
		super(ModuleCategory.MISC, "Unstuck", "Toggle this when an anticheat freeze you mid-air");
		this.registerSetting(new NumberSetting<>("Flags", "Maximum flag before trying to unstuck", 5.0F, 2.0F, 20.0F, 1.0F));
	}
}
