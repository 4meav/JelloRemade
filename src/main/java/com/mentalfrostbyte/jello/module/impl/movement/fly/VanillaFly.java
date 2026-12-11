package com.mentalfrostbyte.jello.module.impl.movement.fly;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Fly): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.fly.VanillaFly.
 */
@InDevelopment
public class VanillaFly extends Module {
	public VanillaFly() {
		super(ModuleCategory.MOVEMENT, "Vanilla", "Regular vanilla fly");
		this.registerSetting(new NumberSetting<>("Speed", "Fly speed", 4.0F, 0.28F, 10.0F, 0.01F));
		this.registerSetting(new BooleanSetting("Kick bypass", "Bypass vanilla kick for flying", true));
	}
}
