package com.mentalfrostbyte.jello.module.impl.misc.gameplay;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of GamePlay): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.misc.gameplay.JartexGamePlay.
 */
@InDevelopment
public class JartexGamePlay extends Module {
	public JartexGamePlay() {
		super(ModuleCategory.MISC, "Jartex", "Gameplay for Jartex network");
	}
}
