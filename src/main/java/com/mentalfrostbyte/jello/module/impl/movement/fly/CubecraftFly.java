package com.mentalfrostbyte.jello.module.impl.movement.fly;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Fly): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.fly.CubecraftFly.
 */
@InDevelopment
public class CubecraftFly extends Module {
	public CubecraftFly() {
		super(ModuleCategory.MOVEMENT, "Cubecraft", "Fly for Cubecraft");
		this.registerSetting(new BooleanSetting("Damage", "Allows you to go infinitly up", false));
	}
}
