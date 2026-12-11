package com.mentalfrostbyte.jello.module.impl.movement.phase;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (mode of Phase): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.phase.NoClipPhase.
 */
@InDevelopment
public class NoClipPhase extends Module {
	public NoClipPhase() {
		super(ModuleCategory.MOVEMENT, "NoClip", "NoClip phase");
	}
}
