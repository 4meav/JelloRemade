package com.mentalfrostbyte.jello.module.impl.item.autogapple;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of AutoGapple): name, category, description and settings from upstream; behaviour is lane M3's.
 * Upstream: module.impl.item.autogapple.HypixelAutoGapple.
 */
@InDevelopment
public class HypixelAutoGapple extends Module {
	public HypixelAutoGapple() {
		super(ModuleCategory.PLAYER, "Hypixel", "Hypixel bypass");
		this.registerSetting(new BooleanSetting("Fire resistance potions", "Automatically drink fire pots", true));
	}
}
