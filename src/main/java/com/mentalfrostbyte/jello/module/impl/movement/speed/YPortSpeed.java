package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Speed): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.speed.YPortSpeed.
 */
@InDevelopment
public class YPortSpeed extends Module {
	public YPortSpeed() {
		super(ModuleCategory.MOVEMENT, "YPort", "YPort speed");
		this.registerSetting(new ModeSetting("Mode", "YPort mode", 0, "NCP", "OldNCP"));
		this.registerSetting(new BooleanSetting("OnGround", "See yourself on ground", true));
	}
}
