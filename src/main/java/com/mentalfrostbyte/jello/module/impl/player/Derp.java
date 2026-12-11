package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M3's.
 * Upstream: module.impl.player.Derp.
 */
@InDevelopment
public class Derp extends Module {
	public Derp() {
		super(ModuleCategory.PLAYER, "Derp", "Spazzes around");
		this.registerSetting(new ModeSetting("Rotation Mode", "Rotation Mode", 0, "Random", "Spin", "None"));
		this.registerSetting(new BooleanSetting("Hit", "Randomly hit", true));
		this.registerSetting(new BooleanSetting("Sneak", "Randomly sneak", true));
	}
}
