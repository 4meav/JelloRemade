package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.player.AntiVoid.
 */
@InDevelopment
public class AntiVoid extends Module {
	public AntiVoid() {
		super(ModuleCategory.PLAYER, "AntiVoid", "Avoids you from falling into the void");
		this.registerSetting(new BooleanSetting("Void", "Catch only above void", true));
		this.registerSetting(new NumberSetting<>("Fall Distance", "Fall distance before catching you", 8.0F, 2.0F, 15.0F, 0.5F));
		this.registerSetting(new ModeSetting("Mode", "AntiVoid method", 0, "Hypixel", "Motion", "TP", "Cubecraft", "Legit"));
	}
}
