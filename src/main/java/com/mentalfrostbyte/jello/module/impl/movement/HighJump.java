package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.movement.highjump.HypixelHighJump;
import com.mentalfrostbyte.jello.module.impl.movement.highjump.MineplexHighJump;
import com.mentalfrostbyte.jello.module.impl.movement.highjump.MinibloxHighJump;
import com.mentalfrostbyte.jello.module.impl.movement.highjump.VanillaHighJump;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.HighJump.
 */
@InDevelopment
public class HighJump extends ModuleWithModuleSettings {
	public HighJump() {
		super(ModuleCategory.MOVEMENT, "HighJump", "Makes you jump higher", new VanillaHighJump(), new MineplexHighJump(), new MinibloxHighJump(), new HypixelHighJump());
	}
}
