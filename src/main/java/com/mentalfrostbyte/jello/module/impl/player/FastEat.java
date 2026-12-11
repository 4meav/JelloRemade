package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M3's.
 * Upstream: module.impl.player.FastEat.
 * <p>Renamed from "FastEat" (research 07 §B); the legacy name keeps old configs and keybinds loading.
 */
@InDevelopment
public class FastEat extends Module {
	public FastEat() {
		super(ModuleCategory.PLAYER, "FastUse", "Allows you to eat faster");
		this.addLegacyName("FastEat");
		this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Basic", "Hypixel", "Timer"));
		this.registerSetting(new NumberSetting<Float>("Speed", "Eating speed.", 0.55F, 0.0F, 1.0F, 0.01F));
	}
}
