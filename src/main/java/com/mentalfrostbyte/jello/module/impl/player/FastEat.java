package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M3's.
 * Upstream: module.impl.player.FastEat.
 */
@InDevelopment
public class FastEat extends Module {
	public FastEat() {
		super(ModuleCategory.PLAYER, "FastEat", "Allows you to eat faster");
		this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Basic", "Hypixel", "Timer"));
		this.registerSetting(new NumberSetting<Float>("Speed", "Eating speed.", 0.55F, 0.0F, 1.0F, 0.01F));
	}
}
