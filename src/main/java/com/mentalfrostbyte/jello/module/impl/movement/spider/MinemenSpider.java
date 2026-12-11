package com.mentalfrostbyte.jello.module.impl.movement.spider;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Spider): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.spider.MinemenSpider.
 */
@InDevelopment
public class MinemenSpider extends Module {
	public MinemenSpider() {
		super(ModuleCategory.MOVEMENT, "Minemen", "Minemen spider");
		this.registerSetting(new BooleanSetting("AutoClimb", "Automatically climbs for you", true));
		this.registerSetting(new BooleanSetting("Ceiling", "Allows you to fly under ceiling", true));
		this.registerSetting(new BooleanSetting("SneakVClip", "Allows you to phase through ground", true));
	}
}
