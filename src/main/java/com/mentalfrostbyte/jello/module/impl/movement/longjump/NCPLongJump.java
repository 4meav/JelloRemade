package com.mentalfrostbyte.jello.module.impl.movement.longjump;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of LongJump): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.longjump.NCPLongJump.
 */
@InDevelopment
public class NCPLongJump extends Module {
	public NCPLongJump() {
		super(ModuleCategory.MOVEMENT, "NCP", "Longjump for NoCheatPlus.");
		this.registerSetting(new NumberSetting<>("Boost", "Longjump boost", 3.0F, 1.0F, 5.0F, 0.01F));
		this.registerSetting(new NumberSetting<>("Duration", "Speed duration", 10.0F, 7.0F, 200.0F, 1.0F));
		this.registerSetting(new ModeSetting("Glide Mode", "The way you will glide", 1, "None", "Basic", "High"));
		this.registerSetting(new ModeSetting("Speed Mode", "The way you will speed", 0, "Basic", "Funcraft", "Hypixel"));
	}
}
