package com.mentalfrostbyte.jello.module.impl.movement.longjump;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of LongJump): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.longjump.CubecraftLongJump.
 */
@InDevelopment
public class CubecraftLongJump extends Module {
	public CubecraftLongJump() {
		super(ModuleCategory.MOVEMENT, "Cubecraft", "Longjump for Cubecraft.");
		this.registerSetting(new NumberSetting<>("Boost", "Longjump boost", 3.0F, 1.0F, 5.0F, 0.01F));
	}
}
