package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.render.chestesp.BoxChestESP;
import com.mentalfrostbyte.jello.module.impl.render.chestesp.OutlineChestESP;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M4's.
 * Upstream: module.impl.render.ChestESP.
 * <p>Renamed from "ChestESP" (research 07 §B); the legacy name keeps old configs and keybinds loading.
 */
@InDevelopment
public class ChestESP extends ModuleWithModuleSettings {
	public ChestESP() {
		super(ModuleCategory.RENDER, "StorageESP", "Allows you to see chests through blocks", new OutlineChestESP(), new BoxChestESP());
		this.addLegacyName("ChestESP");
		this.registerSetting(new BooleanSetting("Show Regular Chests", "Renders the regular chest esp", true));
		this.registerSetting(new ColorSetting("Regular Color", "The render color", ClientColors.LIGHT_GREYISH_BLUE.getColor()));
		this.registerSetting(new BooleanSetting("Show Trapped Chests", "Renders the regular chest esp", true));
		this.registerSetting(new ColorSetting("Trapped Color", "The render color", -13108));
		this.registerSetting(new BooleanSetting("Show Ender Chests", "Renders the regular chest esp", true));
		this.registerSetting(new ColorSetting("Ender Color", "The render color", -1848065));
	}
}
