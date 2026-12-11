package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M3's.
 * Upstream: module.impl.item.AutoTools.
 * <p>Renamed from "AutoTools" (research 07 §B); the legacy name keeps old configs and keybinds loading.
 */
@InDevelopment
public class AutoTools extends Module {
	public AutoTools() {
		super(ModuleCategory.ITEM, "AutoTool", "Picks the best tool when breaking blocks");
		this.addLegacyName("AutoTools");
		this.registerSetting(new ModeSetting("Inv Mode", "The way it will move tools in your inventory", 0, "Basic", "OpenInv", "FakeInv"));
	}
}
