package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Speed): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.speed.InvadedSpeed.
 */
@InDevelopment
public class InvadedSpeed extends Module {
	public InvadedSpeed() {
		super(ModuleCategory.MOVEMENT, "Invaded", "Speed for Invadedlands");
		this.registerSetting(new NumberSetting<Float>("Speed", "Speed value", 3.0F, 0.5F, 9.5F, 0.1F));
	}
}
