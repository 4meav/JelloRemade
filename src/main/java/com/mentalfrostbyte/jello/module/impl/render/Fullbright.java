package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M5's.
 * Upstream: module.impl.render.Fullbright.
 */
@InDevelopment
public class Fullbright extends Module {
	public Fullbright() {
		super(ModuleCategory.RENDER, "Fullbright", "Makes you see in the dark");
		this.registerSetting(new ModeSetting("Type", "Fullbright type", 0, "Normal"));
	}
}
