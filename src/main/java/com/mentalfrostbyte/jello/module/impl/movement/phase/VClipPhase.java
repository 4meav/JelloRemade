package com.mentalfrostbyte.jello.module.impl.movement.phase;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Phase): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.phase.VClipPhase.
 */
@InDevelopment
public class VClipPhase extends Module {
	public VClipPhase() {
		super(ModuleCategory.MOVEMENT, "VClip", "Vclip phase (click shift)");
		this.registerSetting(new NumberSetting<>(
			"Blocks to clip",
			"yes",
			-4,
			-1e2f,
			1e2f,
			0.02f
			));
	}
}
