package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M5's.
 * Upstream: module.impl.gui.jello.ShulkerInfo.
 */
@InDevelopment
public class ShulkerInfo extends Module {
	public ShulkerInfo() {
		super(ModuleCategory.GUI, "ShulkerInfo", "Shows shulker information");
		this.setAvailableOnClassic(false);
	}
}
