package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M6's.
 * Upstream: module.impl.gui.jello.MiniMap.
 */
@InDevelopment
public class MiniMap extends Module {
	public MiniMap() {
		super(ModuleCategory.GUI, "MiniMap", "Shows a mini map");
		this.setAvailableOnClassic(false);
	}
}
