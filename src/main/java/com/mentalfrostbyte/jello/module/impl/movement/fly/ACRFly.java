package com.mentalfrostbyte.jello.module.impl.movement.fly;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Fly): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.fly.ACRFly.
 */
@InDevelopment
public class ACRFly extends Module {
	public ACRFly() {
		super(ModuleCategory.MOVEMENT, "Reloaded", "A fly for AnticheatReloaded");
		this.registerSetting(new NumberSetting<Float>("Speed", "Fly speed", 4.0F, 0.3F, 8.0F, 0.1F));
		this.registerSetting(new BooleanSetting("Offset", "Offset while flying", false));
		this.registerSetting(new BooleanSetting("NoFall", "Avoid getting fall damage when flying down", true));
	}
}
