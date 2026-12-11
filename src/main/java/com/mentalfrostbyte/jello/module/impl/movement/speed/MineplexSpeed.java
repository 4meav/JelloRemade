package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Speed): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.speed.MineplexSpeed.
 */
@InDevelopment
public class MineplexSpeed extends Module {
	public MineplexSpeed() {
		super(ModuleCategory.MOVEMENT, "Mineplex", "Speed for Mineplex");
		this.registerSetting(new BooleanSetting("AutoJump", "Automatically jumps for you.", true));
		this.registerSetting(new BooleanSetting("OnGround", "OnGround Speed.", true));
		this.registerSetting(new NumberSetting<Float>("OnGround Speed", "OnGround value.", 0.8F, 0.3F, 1.5F, 0.01F));
	}
}
