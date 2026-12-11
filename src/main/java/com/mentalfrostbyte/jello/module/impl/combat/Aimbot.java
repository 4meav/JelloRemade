package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.combat.aimbot.BasicAimbot;
import com.mentalfrostbyte.jello.module.impl.combat.aimbot.SmoothAimbot;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.Aimbot.
 */
@InDevelopment
public class Aimbot extends ModuleWithModuleSettings {
	public Aimbot() {
		super(ModuleCategory.COMBAT, "Aimbot", "Automatically aim at players", new BasicAimbot(), new SmoothAimbot());
		this.registerSetting(new BooleanSetting("Players", "Aim at players", true));
		this.registerSetting(new BooleanSetting("Animals/Monsters", "Aim at animals and monsters", false));
		this.registerSetting(new BooleanSetting("Invisible", "Aim at invisible entites", true));
	}
}
