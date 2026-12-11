package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M3's.
 * Upstream: module.impl.item.ChestStealer.
 */
@InDevelopment
public class ChestStealer extends Module {
	public ChestStealer() {
		super(ModuleCategory.ITEM, "ChestStealer", "Steals items from chest");
		this.registerSetting(new BooleanSetting("Aura", "Automatically open chests near you.", false));
		this.registerSetting(new BooleanSetting("Ignore Junk", "Ignores useless items.", true));
		this.registerSetting(new BooleanSetting("Fix ViaVersion", "Fixes ViaVersion delay.", true));
		this.registerSetting(new BooleanSetting("Close", "Automatically closes the chest when done", true));
		this.registerSetting(new NumberSetting<>("Delay", "Click delay", 0.2F, 0.0F, 1.0F, 0.01F));
		this.registerSetting(new NumberSetting<>("First Item", "Tick delay before grabbing first item", 0.2F, 0.0F, 1.0F, 0.01F));
	}
}
