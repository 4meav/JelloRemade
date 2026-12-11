package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.item.AutoMLG.
 */
@InDevelopment
public class AutoMLG extends Module {
	public AutoMLG() {
		super(ModuleCategory.ITEM, "AutoMLG", "Automatically places water when falling");
		this.registerSetting(new BooleanSetting("Cubecraft", "Cubecraft bypass", true));
	}
}
