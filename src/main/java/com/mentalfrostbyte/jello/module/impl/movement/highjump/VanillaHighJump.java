package com.mentalfrostbyte.jello.module.impl.movement.highjump;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of HighJump): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.highjump.VanillaHighJump.
 */
@InDevelopment
public class VanillaHighJump extends Module {
	public VanillaHighJump() {
		super(ModuleCategory.MOVEMENT, "Vanilla", "Highjump for minecraft vanilla");
		this.registerSetting(new NumberSetting<>("Motion", "Highjump motion", 0.75F, 0.42F, 5.0F, 0.05F));
	}
}
