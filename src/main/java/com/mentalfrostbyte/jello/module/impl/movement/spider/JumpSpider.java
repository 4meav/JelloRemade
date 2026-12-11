package com.mentalfrostbyte.jello.module.impl.movement.spider;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Spider): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.spider.JumpSpider.
 */
@InDevelopment
public class JumpSpider extends Module {
	public JumpSpider() {
		super(ModuleCategory.MOVEMENT, "Jump", "Jump spider");
		this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Spartan"));
		this.registerSetting(new BooleanSetting("AutoJump", "Automatically jumps for you", true));
	}
}
