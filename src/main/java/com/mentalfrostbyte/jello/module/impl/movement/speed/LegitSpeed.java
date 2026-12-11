package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Speed): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.speed.LegitSpeed.
 */
@InDevelopment
public class LegitSpeed extends Module {
	public LegitSpeed() {
		super(ModuleCategory.MOVEMENT, "Legit", "Legit Sprint jumping.");
		this.registerSetting(new BooleanSetting("Sprint", "Sprints when walking", true));
		this.registerSetting(new BooleanSetting("AutoJump", "Automatically jumps for you.", true));
	}
}
