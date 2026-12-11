package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.player.Parkour.
 */
@InDevelopment
public class Parkour extends Module {
	public Parkour() {
		super(ModuleCategory.PLAYER, "Parkour", "Automatically jumps at the edge of blocks");
	}
}
