package com.mentalfrostbyte.jello.module.impl.movement.clicktp;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of ClickTP): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.clicktp.BasicClickTP.
 */
@InDevelopment
public class BasicClickTP extends Module {
	public BasicClickTP() {
		super(ModuleCategory.MOVEMENT, "Basic", "Basic click tp");
	}
}
