package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M6's.
 * Upstream: module.impl.gui.jello.ActiveMods.
 */
@InDevelopment
public class ActiveMods extends Module {
	public ActiveMods() {
		super(ModuleCategory.GUI, "ActiveMods", "Renders active mods");
		this.registerSetting(new ModeSetting("Size", "The font size", 0, "Normal", "Small", "Tiny"));
		this.registerSetting(new BooleanSetting("Animations", "Scale in animation", true));
		this.registerSetting(new BooleanSetting("Sound", "Toggle sound", true));
		this.setAvailableOnClassic(false);
	}
}
