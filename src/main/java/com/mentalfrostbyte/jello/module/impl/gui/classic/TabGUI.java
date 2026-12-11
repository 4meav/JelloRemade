package com.mentalfrostbyte.jello.module.impl.gui.classic;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M6's.
 * Upstream: module.impl.gui.classic.TabGUI.
 */
@InDevelopment
public class TabGUI extends Module {
	public TabGUI() {
		super(ModuleCategory.GUI, "TabGUI", "Manage mods without opening the ClickGUI");
	}
}
