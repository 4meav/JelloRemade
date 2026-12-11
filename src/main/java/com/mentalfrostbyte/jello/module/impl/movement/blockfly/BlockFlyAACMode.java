package com.mentalfrostbyte.jello.module.impl.movement.blockfly;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of BlockFly): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.blockfly.BlockFlyAACMode.
 */
@InDevelopment
public class BlockFlyAACMode extends Module {
	public BlockFlyAACMode() {
		super(ModuleCategory.MOVEMENT, "AAC", "Places block underneath if it is in hand");
		this.registerSetting(new BooleanSetting("Haphe (AACAP)", "Never let's you touch the ground.", false));
	}
}
