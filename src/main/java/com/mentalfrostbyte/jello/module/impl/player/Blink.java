package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.player.Blink.
 */
@InDevelopment
public class Blink extends Module {
	public Blink() {
		super(ModuleCategory.PLAYER, "Blink", "Stops your packets to blink");
	}
}
