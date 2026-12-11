package com.mentalfrostbyte.jello.module.impl.world.disabler;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Disabler): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.world.disabler.CustomDisabler.
 * <p>Stub note: upstream also added one cancel toggle per 1.16 packet class and per CEntityAction/CPlayerDigging
 * action, generated at runtime; lane M7 rebuilds those from the 26.3 packet types.
 */
@InDevelopment
public class CustomDisabler extends Module {
	public CustomDisabler() {
		super(ModuleCategory.EXPLOIT, "Custom", "Customizable disabler ");
		this.registerSetting(new BooleanSetting(
			"Log cancelled packets",
			"Logs what type of packets were cancelled",
			false
			));
	}
}
