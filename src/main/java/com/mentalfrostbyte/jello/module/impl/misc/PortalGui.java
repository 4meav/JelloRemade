package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M3's.
 * Upstream: module.impl.misc.PortalGui.
 */
@InDevelopment
public class PortalGui extends Module {
	public PortalGui() {
		super(ModuleCategory.MISC, "PortalGui", "Allows GUIs while in nether portal");
	}
}
