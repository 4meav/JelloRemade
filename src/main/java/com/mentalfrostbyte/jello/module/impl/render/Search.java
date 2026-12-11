package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M4's.
 * Upstream: module.impl.render.Search.
 * <p>Renamed from "Search" (research 07 §B); the legacy name keeps old configs and keybinds loading.
 */
@InDevelopment
public class Search extends Module {
	public Search() {
		super(ModuleCategory.RENDER, "BlockESP", "Searches blocks through the world");
		this.addLegacyName("Search");
		this.registerSetting(new NumberSetting<>("Chunk Range", "Range at which search scans blocks", 5.0F, 1.0F, 12.0F, 1.0F));
		this.registerSetting(new NumberSetting<>("Tick Delay", "Delay between each refresh (greatly increases performance)", 50, 0, 500, 50));
		this.registerSetting(new BooleanSetting("Holes", "Shows 1x1 explosion protection holes", false));
		this.registerSetting(new ColorSetting("Color", "The rendered block color", ClientColors.MID_GREY.getColor(), true));
		this.registerSetting(new BooleanListSetting("Blocks", "Blocks to render", true));
	}
}
