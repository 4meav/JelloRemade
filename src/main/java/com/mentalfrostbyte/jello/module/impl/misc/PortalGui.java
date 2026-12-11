package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M3's.
 * Upstream: module.impl.misc.PortalGui.
 * <p>Renamed from "PortalGui" (research 07 §B); the legacy name keeps old configs and keybinds loading.
 */
@InDevelopment
public class PortalGui extends Module {
	public PortalGui() {
		super(ModuleCategory.MISC, "Portals", "Allows GUIs while in nether portal");
		this.addLegacyName("PortalGui");
	}
}
