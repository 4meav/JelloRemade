package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.AntiBot.
 * <p>Stub note: dropped .addObserver(...).
 */
@InDevelopment
public class AntiBot extends Module {
	public AntiBot() {
		super(ModuleCategory.COMBAT, "AntiBot", "Avoid the client to focus bots.");
		this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Advanced", "Hypixel"));
	}
}
