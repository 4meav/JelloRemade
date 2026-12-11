package com.mentalfrostbyte.jello.module.impl.combat.aimbot;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Aimbot): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.aimbot.SmoothAimbot.
 */
@InDevelopment
public class SmoothAimbot extends Module {
	public SmoothAimbot() {
		super(ModuleCategory.COMBAT, "Smooth", "Automatically aims at players");
		this.registerSetting(new NumberSetting<>("Range", "Range value", 4.0F, 2.8F, 8.0F, 0.01F));
	}
}
