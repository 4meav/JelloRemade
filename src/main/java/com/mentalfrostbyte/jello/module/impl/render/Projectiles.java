package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M4's.
 * Upstream: module.impl.render.Projectiles.
 */
@InDevelopment
public class Projectiles extends Module {
	public Projectiles() {
		super(ModuleCategory.RENDER, "Projectiles", "Predict the path of a projectile");
		this.setAvailableOnClassic(false);
	}
}
