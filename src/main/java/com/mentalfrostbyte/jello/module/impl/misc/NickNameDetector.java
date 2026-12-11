package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.misc.NickNameDetector.
 */
@InDevelopment
public class NickNameDetector extends Module {
	public NickNameDetector() {
		super(ModuleCategory.MISC, "NickNameDetector", "Detect if a player has a custom name");
	}
}
