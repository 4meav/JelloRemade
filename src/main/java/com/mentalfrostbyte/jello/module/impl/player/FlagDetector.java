package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M3's.
 * Upstream: module.impl.player.FlagDetector.
 */
@InDevelopment
public class FlagDetector extends Module {
	public FlagDetector() {
		super(ModuleCategory.PLAYER, "FlagDetector", "Detects flags");
	}
}
