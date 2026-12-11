package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.CorrectMovement.
 */
@InDevelopment
public class CorrectMovement extends Module {
	public CorrectMovement() {
		super(ModuleCategory.MOVEMENT, "CorrectMovement", "Correct your movement.");
	}
}
