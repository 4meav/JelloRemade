package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.Jesus.
 */
@InDevelopment
public class Jesus extends Module {
	public Jesus() {
		super(ModuleCategory.MOVEMENT, "Jesus", "Where's the scientific proof?");
		this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Basic", "Dolphin"));
		this.registerSetting(new BooleanSetting("Swim up", "Automatically swim up", true));
	}
}
