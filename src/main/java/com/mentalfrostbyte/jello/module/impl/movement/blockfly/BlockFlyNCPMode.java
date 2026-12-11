package com.mentalfrostbyte.jello.module.impl.movement.blockfly;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of BlockFly): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.blockfly.BlockFlyNCPMode.
 */
@InDevelopment
public class BlockFlyNCPMode extends Module {
	public BlockFlyNCPMode() {
		super(ModuleCategory.MOVEMENT, "NCP", "Places block underneath");
		this.registerSetting(new ModeSetting("Speed Mode", "Speed mode", 0, "None", "Jump", "AAC", "Slow", "Sneak"));
		this.registerSetting(new BooleanSetting("KeepRotations", "Keeps your rotations.", true));
		this.registerSetting(new NumberSetting<>("Extend", "Extend value", 0.0F, 0.0F, 6.0F, 0.1F));
		this.registerSetting(new BooleanSetting("Downwards", "Allows you to go down when sneaking.", true));
	}
}
