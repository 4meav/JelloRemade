package com.mentalfrostbyte.jello.module.impl.combat.criticals;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Criticals): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.criticals.AAC4Criticals.
 */
@InDevelopment
public class AAC4Criticals extends Module {
	public AAC4Criticals() {
		super(ModuleCategory.COMBAT, "AAC 4", "Criticals for aac 4.*");
		this.registerSetting(new BooleanSetting("KillAura", "Criticals only if KillAura is enabled", false));
	}
}
