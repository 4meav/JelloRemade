package com.mentalfrostbyte.jello.module.impl.render.classic.esp;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of ESP): name, category, description and settings from upstream; behaviour is lane M4's.
 * Upstream: module.impl.render.classic.esp.TwoDESP.
 */
@InDevelopment
public class TwoDESP extends Module {
	public TwoDESP() {
		super(ModuleCategory.RENDER, "2D Esp", "You know what it is");
		this.registerSetting(new BooleanSetting("Show Health", "Shows a health bar", true));
	}
}
