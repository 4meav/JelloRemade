package com.mentalfrostbyte.jello.module.impl.combat.criticals;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Criticals): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.criticals.NoGroundCriticals.
 */
@InDevelopment
public class NoGroundCriticals extends Module {
	public NoGroundCriticals() {
		super(ModuleCategory.COMBAT, "NoGround", "NoGround criticals");
		this.registerSetting(new ModeSetting("Offset", "The way you will fake no ground", 0, "Vanilla", "OldHypixel"));
		this.registerSetting(new BooleanSetting("Avoid Fall Damage", "Avoid fall damages.", true));
	}
}
