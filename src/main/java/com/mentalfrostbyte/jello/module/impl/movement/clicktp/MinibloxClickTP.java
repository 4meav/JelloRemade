package com.mentalfrostbyte.jello.module.impl.movement.clicktp;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of ClickTP): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.clicktp.MinibloxClickTP.
 */
@InDevelopment
public class MinibloxClickTP extends Module {
	public MinibloxClickTP() {
		super(ModuleCategory.MOVEMENT, "Miniblox", "Click TP for Miniblox");
		this.registerSetting(new BooleanSetting(
			"Funny movement packets",
			"In hopes that Miniblox will lagback us where we teleported to",
			true
			));
		this.registerSetting(new NumberSetting<>(
			"Funny movements",
			"Number of funny movements to make",
			6,
			1, 200, 1
			));
	}
}
