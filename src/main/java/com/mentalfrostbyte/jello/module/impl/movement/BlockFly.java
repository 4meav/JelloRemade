package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.movement.blockfly.BlockFlyAACMode;
import com.mentalfrostbyte.jello.module.impl.movement.blockfly.BlockFlyHypixelMode;
import com.mentalfrostbyte.jello.module.impl.movement.blockfly.BlockFlyNCPMode;
import com.mentalfrostbyte.jello.module.impl.movement.blockfly.BlockFlySmoothMode;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.BlockFly.
 */
@InDevelopment
public class BlockFly extends ModuleWithModuleSettings {
	public BlockFly() {
		super(ModuleCategory.MOVEMENT, "BlockFly", "Allows you to automatically bridge", new BlockFlyNCPMode(), new BlockFlyAACMode(), new BlockFlySmoothMode(), new BlockFlyHypixelMode());
		this.registerSetting(new ModeSetting("ItemSpoof", "Item spoofing mode", 2, "None", "Switch", "Spoof", "LiteSpoof"));
		this.registerSetting(new ModeSetting("Tower Mode", "Tower mode", 1, "None", "NCP", "AAC", "Vanilla"));
		this.registerSetting(new ModeSetting("Picking mode", "The way it will move blocks in your inventory.", 0,
			"Basic", "FakeInv", "OpenInv"));
		this.registerSetting(new BooleanSetting("Tower while moving", "Allows you to tower while moving.", false));
		this.registerSetting(new BooleanSetting("Show Block Amount", "Shows the amount of blocks in your inventory.", true));
		this.registerSetting(new BooleanSetting("NoSwing", "Removes the swing animation.", true));
		this.registerSetting(new BooleanSetting("Intelligent Block Picker", "Always get the biggest blocks stack.", true));
		this.registerSetting(new BooleanSetting("No Sprint", "Disable sprint.", false));
	}
}
