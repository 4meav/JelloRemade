package com.mentalfrostbyte.jello.module.impl.movement.clicktp;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of ClickTP): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.clicktp.SpartanClickTP.
 */
@InDevelopment
public class SpartanClickTP extends Module {
	public SpartanClickTP() {
		super(ModuleCategory.MOVEMENT, "Spartan", "ClickTP for spartan anticheat");
	}
}
