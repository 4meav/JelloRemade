package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.movement.phase.FullBlockPhase;
import com.mentalfrostbyte.jello.module.impl.movement.phase.MinibloxPhase;
import com.mentalfrostbyte.jello.module.impl.movement.phase.NCPPhase;
import com.mentalfrostbyte.jello.module.impl.movement.phase.NoClipPhase;
import com.mentalfrostbyte.jello.module.impl.movement.phase.UnfullPhase;
import com.mentalfrostbyte.jello.module.impl.movement.phase.VClipPhase;
import com.mentalfrostbyte.jello.module.impl.movement.phase.VanillaPhase;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.Phase.
 */
@InDevelopment
public class Phase extends ModuleWithModuleSettings {
	public Phase() {
		super(ModuleCategory.MOVEMENT, "Phase", "Allows you to go through blocks", new FullBlockPhase(), new NCPPhase(), new NoClipPhase(), new UnfullPhase(), new VClipPhase(), new VanillaPhase(), new MinibloxPhase());
	}
}
