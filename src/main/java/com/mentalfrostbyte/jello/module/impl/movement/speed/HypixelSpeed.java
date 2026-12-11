package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Speed): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.speed.HypixelSpeed.
 */
@InDevelopment
public class HypixelSpeed extends Module {
	public HypixelSpeed() {
		super(ModuleCategory.MOVEMENT, "Hypixel", "Speed for Hypixel");
		this.registerSetting(new BooleanSetting("AutoJump", "Automatically jumps for you.", true));
		this.registerSetting(new BooleanSetting("Timer", "Use timer", true));
		this.registerSetting(new BooleanSetting("GroundSpeed", "Move faster on ground", true));
		this.registerSetting(new BooleanSetting("BorderJump", "Automatically jumps off edges with speed", true));
	}
}
