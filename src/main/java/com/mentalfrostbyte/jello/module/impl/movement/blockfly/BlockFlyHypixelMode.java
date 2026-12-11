package com.mentalfrostbyte.jello.module.impl.movement.blockfly;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of BlockFly): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.blockfly.BlockFlyHypixelMode.
 */
@InDevelopment
public class BlockFlyHypixelMode extends Module {
	public BlockFlyHypixelMode() {
		super(ModuleCategory.MOVEMENT, "Hypixel", "Places block underneath");
		this.registerSetting(new ModeSetting("Speed Mode", "Speed mode", 0, "None", "Jump", "Constant", "AAC", "Cubecraft", "Slow", "Sneak"));
		this.registerSetting(new BooleanSetting("KeepRotations", "Keeps your rotations.", true));
		this.registerSetting(new BooleanSetting("Downwards", "Allows you to go down when sneaking.", true));
		this.registerSetting(new NumberSetting<>("Constant Speed", "Constant speed", 0.0F, 0.0F, 6.0F, 0.1F));
	}
}
