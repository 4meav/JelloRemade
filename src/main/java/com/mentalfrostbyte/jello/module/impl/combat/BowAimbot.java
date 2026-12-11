package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.BowAimbot.
 */
@InDevelopment
public class BowAimbot extends Module {
	public BowAimbot() {
		super(ModuleCategory.COMBAT, "BowAimbot", "Automatically aims at players while using a bow");
		this.registerSetting(new ModeSetting("Sort mode", "Sort mode", 0, "Angle", "Range"));
		this.registerSetting(new NumberSetting<Float>("Range", "Range value", 70.0F, 10.0F, 100.0F, 1.0F));
		this.registerSetting(new BooleanSetting("Silent", "Server-sided rotations.", false));
		this.registerSetting(new BooleanSetting("Teams", "Target team", true));
		this.registerSetting(new BooleanSetting("Players", "Target players", true));
		this.registerSetting(new BooleanSetting("Animals/Monsters", "Target animals and monsters", false));
		this.registerSetting(new BooleanSetting("Anti-Bot", "Doesn't target bots", true));
		this.registerSetting(new BooleanSetting("Invisible", "Target invisible entites", true));
	}
}
