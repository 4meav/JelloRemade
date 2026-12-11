package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Speed): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.speed.TestSpeed.
 */
@InDevelopment
public class TestSpeed extends Module {
	public TestSpeed() {
		super(ModuleCategory.MOVEMENT, "TestSpeed", "Legit Sprint jumping.");
		this.registerSetting(new BooleanSetting("Sprint", "Sprints when walking", true));
		this.registerSetting(new BooleanSetting("AutoJump", "Automatically jumps for you.", true));
	}
}
