package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Speed): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.speed.LowHopSpeed.
 */
@InDevelopment
public class LowHopSpeed extends Module {
	public LowHopSpeed() {
		super(ModuleCategory.MOVEMENT, "LowHop", "Low-hop speed");
		this.registerSetting(new BooleanSetting("Low TargetStrafe", "keeps lowhopping when using space to targetstrafe", true));
	}
}
