package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M4's.
 * Upstream: module.impl.world.NewChunks.
 */
@InDevelopment
public class NewChunks extends Module {
	public NewChunks() {
		super(ModuleCategory.WORLD, "NewChunks", "Detects new chunks on non vanilla servers");
	}
}
