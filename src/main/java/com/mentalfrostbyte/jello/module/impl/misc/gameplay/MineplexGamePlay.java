package com.mentalfrostbyte.jello.module.impl.misc.gameplay;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of GamePlay): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.misc.gameplay.MineplexGamePlay.
 */
@InDevelopment
public class MineplexGamePlay extends Module {
	public MineplexGamePlay() {
		super(ModuleCategory.MISC, "Mineplex", "Gameplay for Mineplex");
	}
}
