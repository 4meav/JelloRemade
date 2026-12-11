package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.movement.spider.JumpSpider;
import com.mentalfrostbyte.jello.module.impl.movement.spider.MinemenSpider;
import com.mentalfrostbyte.jello.module.impl.movement.spider.VanillaSpider;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.Spider.
 */
@InDevelopment
public class Spider extends ModuleWithModuleSettings {
	public Spider() {
		super(ModuleCategory.MOVEMENT, "Spider", "Climp walls like spiders", new VanillaSpider(), new JumpSpider(), new MinemenSpider());
	}
}
