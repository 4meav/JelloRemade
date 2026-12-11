package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Speed): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.speed.CubecraftSpeed.
 */
@InDevelopment
public class CubecraftSpeed extends Module {
	public CubecraftSpeed() {
		super(ModuleCategory.MOVEMENT, "Cubecraft", "Speed for Cubecraft");
		this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Basic", "Hop", "YPort"));
		this.registerSetting(new NumberSetting<Float>("Speed", "Speed value", 0.75F, 0.1F, 1.0F, 0.01F));
		this.registerSetting(new BooleanSetting("AutoJump", "Automatically jumps for you.", false));
	}
}
