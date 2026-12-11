package com.mentalfrostbyte.jello.module.impl.movement.spider;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Spider): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.spider.VanillaSpider.
 */
@InDevelopment
public class VanillaSpider extends Module {
	public VanillaSpider() {
		super(ModuleCategory.MOVEMENT, "Vanilla", "Spider for Vanilla");
		this.registerSetting(new NumberSetting<Float>("Motion", "Spider motion", 0.35F, 0.2F, 1.0F, 0.05F));
	}
}
