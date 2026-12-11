package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M5's.
 * Upstream: module.impl.render.NoServerInfo.
 */
@InDevelopment
public class NoServerInfo extends Module {
	public NoServerInfo() {
		super(ModuleCategory.RENDER, "NoServerInfo", "Hides the server scoreboard and boss bar at top");
	}
}
