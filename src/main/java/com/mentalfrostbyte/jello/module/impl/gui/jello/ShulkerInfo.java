package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M5's.
 * Upstream: module.impl.gui.jello.ShulkerInfo.
 * <p>Renamed from "ShulkerInfo" (research 07 §B); the legacy name keeps old configs and keybinds loading.
 */
@InDevelopment
public class ShulkerInfo extends Module {
	public ShulkerInfo() {
		super(ModuleCategory.GUI, "BetterTooltips", "Shows shulker information");
		this.addLegacyName("ShulkerInfo");
		this.setAvailableOnClassic(false);
	}
}
