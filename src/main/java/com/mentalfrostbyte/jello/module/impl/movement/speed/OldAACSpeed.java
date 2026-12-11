package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Speed): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.speed.OldAACSpeed.
 */
@InDevelopment
public class OldAACSpeed extends Module {
	public OldAACSpeed() {
		super(ModuleCategory.MOVEMENT, "OldAAC", "Speed for old version of AAC");
		this.registerSetting(new BooleanSetting("Auto Jump", "Automatically jumps for you.", true));
	}
}
