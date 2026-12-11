package com.mentalfrostbyte.jello.module.impl.movement.highjump;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of HighJump): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.highjump.MineplexHighJump.
 */
@InDevelopment
public class MineplexHighJump extends Module {
	public MineplexHighJump() {
		super(ModuleCategory.MOVEMENT, "Mineplex", "Highjump for Mineplex");
		this.registerSetting(new NumberSetting<Float>("Motion", "Highjump motion", 1.1F, 0.42F, 5.0F, 0.05F));
		this.registerSetting(new BooleanSetting("Disable", "Disable on landing.", true));
		this.registerSetting(new BooleanSetting("Fake fly", "Am i flying ?", false));
	}
}
