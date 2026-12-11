package com.mentalfrostbyte.jello.module.impl.player.nofall;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of NoFall): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.player.nofall.Hypixel2NoFall.
 */
@InDevelopment
public class Hypixel2NoFall extends Module {
	public Hypixel2NoFall() {
		super(ModuleCategory.PLAYER, "Hypixel2", "2nd Hypixel NoFall");
	}
}
