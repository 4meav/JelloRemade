package com.mentalfrostbyte.jello.module.impl.combat.criticals;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of Criticals): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.criticals.HoverCriticals.
 */
@InDevelopment
public class HoverCriticals extends Module {
	public HoverCriticals() {
		super(ModuleCategory.COMBAT, "Hover", "Hover criticals");
	}
}
