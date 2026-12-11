package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M6's.
 * Upstream: module.impl.gui.jello.InfoHUD.
 */
@InDevelopment
public class InfoHUD extends Module {
	public InfoHUD() {
		super(ModuleCategory.GUI, "Info HUD", "Shows a bunch of usefull stuff");
		this.registerSetting(new ModeSetting("Cords", "Coordinate display type", 1, "None", "Normal", "Precise"));
		this.registerSetting(new BooleanSetting("Show Player", "Renders a miniature version of your character", true));
		this.registerSetting(new BooleanSetting("Show Armor", "Shows your armor's status", true));
		this.registerSetting(new BooleanSetting("Move chat up", "Moves the chat gui up", true));
		this.setAvailableOnClassic(false);
	}
}
