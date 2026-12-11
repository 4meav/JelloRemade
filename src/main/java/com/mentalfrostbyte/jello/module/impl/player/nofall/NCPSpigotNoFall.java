package com.mentalfrostbyte.jello.module.impl.player.nofall;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of NoFall): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.player.nofall.NCPSpigotNoFall.
 */
@InDevelopment
public class NCPSpigotNoFall extends Module {
	public NCPSpigotNoFall() {
		super(ModuleCategory.PLAYER, "NCPSpigot", "NoFall for NCP (Spigot)");
	}
}
