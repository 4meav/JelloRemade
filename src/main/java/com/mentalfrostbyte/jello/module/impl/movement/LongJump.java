package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.movement.longjump.CubecraftLongJump;
import com.mentalfrostbyte.jello.module.impl.movement.longjump.NCPLongJump;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.LongJump.
 */
@InDevelopment
public class LongJump extends ModuleWithModuleSettings {
	public LongJump() {
		super(ModuleCategory.MOVEMENT, "LongJump", "Makes you jump far away", new NCPLongJump(), new CubecraftLongJump());
		this.registerSetting(new BooleanSetting("Auto Disable", "Disable Longjump when landing", true));
		this.registerSetting(new BooleanSetting("BorderJump", "Jumps when you are close to a border", true));
		this.registerSetting(new BooleanSetting("Auto Jump", "Automatically jumps when you can", true));
	}
}
