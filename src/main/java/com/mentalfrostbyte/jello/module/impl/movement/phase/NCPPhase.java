package com.mentalfrostbyte.jello.module.impl.movement.phase;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Phase): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.phase.NCPPhase.
 */
@InDevelopment
public class NCPPhase extends Module {
	public NCPPhase() {
		super(ModuleCategory.MOVEMENT, "NCP", "Phase for NCP anticheat");
		this.registerSetting(new BooleanSetting("Hypixel", "Hypixel bypass", true));
	}
}
