package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.TargetStrafe.
 * <p>Stub note: dropped .addObserver(...).
 */
@InDevelopment
public class TargetStrafe extends Module {
	public TargetStrafe() {
		super(ModuleCategory.MOVEMENT, "TargetStrafe", "Allows you to strafe arround targets with speed");
		this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Basic", "Ninja", "Random"));
		this.registerSetting(new NumberSetting<Float>("Radius", "Radius of the circle", 2.0F, 1.0F, 6.0F, 0.01F));
		this.registerSetting(new BooleanSetting("Only speed", "Use target strafe only when speed is enabled", true));
		this.registerSetting(new BooleanSetting("Hold Spacebar", "Use target strafe only when spacebar is held down", true));
		this.registerSetting(new BooleanSetting("Anti Scaffold", "Prevents strafing when scaffolding", true));
		this.registerSetting(new ModeSetting("AntiVoid", "The way you will avoid the void", 0, "Smart", "Halt", "Command", "None"));
	}
}
