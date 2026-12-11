package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M3's.
 * Upstream: module.impl.item.InvManager.
 * <p>Renamed from "InvManager" (research 07 §B); the legacy name keeps old configs and keybinds loading.
 */
@InDevelopment
public class InvManager extends Module {
	public InvManager() {
		super(ModuleCategory.ITEM, "InventoryTweaks", "Drops all useless items from your inventory");
		this.addLegacyName("InvManager");
		this.registerSetting(new ModeSetting("Mode", "The way it will move items in your inventory", 0, "Basic", "OpenInv", "FakeInv"));
		this.registerSetting(new NumberSetting<Float>("Delay", "Inventory clicks delay", 0.3F, 0.01F, 1.0F, 0.01F));
		this.registerSetting(new NumberSetting<Float>("Block Cap", "Maximum blocks.", 150.0F, 0.0F, 256.0F, 10.0F));
		this.registerSetting(new ModeSetting("Clean Type", "Clean type", 0, "Skywars", "All"));
		this.registerSetting(new BooleanSetting("Fake Items", "Bypass for fake items (AAC).", false));
		this.registerSetting(new BooleanSetting("Cleaner", "Cleans your inventory.", true));
		this.registerSetting(new BooleanSetting("Sword", "Keeps only sword as weapon.", true));
		this.registerSetting(new ModeSetting("Tools", "How tools are handled.", 0, "Keep", "Organize", "Throw"));
		this.registerSetting(new BooleanSetting("Archery", "Cleans bows and arrows.", true));
		this.registerSetting(new BooleanSetting("Food", "Cleans food. Keeps Golden Apples.", false));
		this.registerSetting(new BooleanSetting("Heads", "Cleans Heads.", false));
		this.registerSetting(new BooleanSetting("Auto Shield", "Automatically equip shields for 1.9+.", false));
	}
}
