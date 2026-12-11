package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M6's.
 * Upstream: module.impl.gui.jello.Coords.
 */
@InDevelopment
public class Coords extends Module {
	public Coords() {
		super(ModuleCategory.GUI, "Coords", "Displays coordinates");
	}
}
