package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M3's.
 * Upstream: module.impl.player.XCarry.
 */
@InDevelopment
public class XCarry extends Module {
	public XCarry() {
		super(ModuleCategory.PLAYER, "XCarry", "Allows you to carry more items in your inventory");
	}
}
