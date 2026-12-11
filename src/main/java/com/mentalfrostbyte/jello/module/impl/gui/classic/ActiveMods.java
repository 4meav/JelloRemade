package com.mentalfrostbyte.jello.module.impl.gui.classic;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M6's.
 * Upstream: module.impl.gui.classic.ActiveMods.
 */
@InDevelopment
public class ActiveMods extends Module {
	public ActiveMods() {
		super(ModuleCategory.RENDER, "ActiveMods", "Shows active mods");
		this.registerSetting(new ModeSetting("Outline", "Outline", 0, "All", "Left", "Right", "None"));
		this.registerSetting(new ModeSetting("Animation", "Animation", 0, "Smooth", "Slide", "Both", "None"));
		this.registerSetting(new BooleanSetting("Sound", "Toggle sound", true));
	}
}
