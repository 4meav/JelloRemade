package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.movement.clicktp.BasicClickTP;
import com.mentalfrostbyte.jello.module.impl.movement.clicktp.MinibloxClickTP;
import com.mentalfrostbyte.jello.module.impl.movement.clicktp.SpartanClickTP;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.ClickTP.
 */
@InDevelopment
public class ClickTP extends ModuleWithModuleSettings {
	public ClickTP() {
		super(ModuleCategory.MOVEMENT, "ClickTP", "TP's you when you click", new BasicClickTP(), new MinibloxClickTP(), new SpartanClickTP());
		this.registerSetting(new BooleanSetting("Sneak", "Allows teleport only when sneaking", true));
		this.registerSetting(new BooleanSetting("Auto Disable", "Disable ClickTP after teleporting", true));
		this.registerSetting(new NumberSetting<>("Maximum range", "Maximum range of the teleport", 100.0F, 10.0F, 300.0F, 1.0F));
	}
}
