package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Speed): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.speed.SlowHopSpeed.
 */
@InDevelopment
public class SlowHopSpeed extends Module {
	public SlowHopSpeed() {
		super(ModuleCategory.MOVEMENT, "SlowHop", "SlowHop speed");
		this.registerSetting(new BooleanSetting("AutoJump", "Automatically jumps for you.", true));
	}
}
