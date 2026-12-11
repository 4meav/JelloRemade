package com.mentalfrostbyte.jello.module.impl.player.nofall;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of NoFall): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.player.nofall.VanillaNoFall.
 */
@InDevelopment
public class VanillaNoFall extends Module {
	public VanillaNoFall() {
		super(ModuleCategory.PLAYER, "Vanilla", "Vanilla NoFall");
		this.registerSetting(new ModeSetting(
			"Method",
			"How to stop fall damage?",
			"Modify",
			"Packet", "Modify"
			));
		this.registerSetting(new BooleanSetting(
			"Reset fall distance",
			"Reset fall distance?",
			false
			));
	}
}
