package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.Teams.
 */
@InDevelopment
public class Teams extends Module {
	public Teams() {
		super(ModuleCategory.COMBAT, "Teams", "Avoid combat module to target your team mates");
	}
}
