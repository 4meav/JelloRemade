package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M3's.
 * Upstream: module.impl.item.AutoPotion.
 */
@InDevelopment
public class AutoPotion extends Module {
	public AutoPotion() {
		super(ModuleCategory.ITEM, "AutoPotion", "Automatically throws potion to regen or speed up");
		this.registerSetting(new NumberSetting<Float>("Health", "Maximum health before healing.", 6.0F, 0.5F, 10.0F, 0.5F));
		this.registerSetting(new BooleanSetting("Predict", "Predicts where to pot when moving.", true));
		this.registerSetting(new BooleanSetting("Instant", "Instant potting (more packets).", false));
		this.registerSetting(new BooleanSetting("Speed", "Uses Speed pots.", true));
		this.registerSetting(new BooleanSetting("Regen", "Uses Regen pots.", true));
		this.registerSetting(new BooleanSetting("Custom potion", "Allow the use of custom potions", false));
		this.registerSetting(new BooleanSetting("In fight", "Allows using autopot with killaura", true));
	}
}
