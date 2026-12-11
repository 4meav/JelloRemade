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

	/** True while AutoMLG aims and places water; Jesus then lets the player fall into the liquid. TODO(M2): port. */
	public boolean isPlacing() {
		return false;
	}
}
