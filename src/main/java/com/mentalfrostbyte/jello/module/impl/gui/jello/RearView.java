package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M6's.
 * Upstream: module.impl.gui.jello.RearView.
 */
@InDevelopment
public class RearView extends Module {
	public RearView() {
		super(ModuleCategory.GUI, "RearView", "See behind you");
		this.registerSetting(new BooleanSetting("Show in GUI", "Makes the Rear View visible in guis", false));
		this.registerSetting(new BooleanSetting("Smart Visibility", "Only pops up when a player is behind you", false));
		this.registerSetting(new NumberSetting<Integer>("Size", "The rear view width", 400.0F, 120.0F, 1000.0F, 1.0F));
		this.setAvailableOnClassic(false);
	}
}
