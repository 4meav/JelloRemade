package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.AutoClicker.
 */
@InDevelopment
public class AutoClicker extends Module {
	public AutoClicker() {
		super(ModuleCategory.COMBAT, "AutoClicker", "Longpress your attack keybind to hit entities automaticly");
		this.registerSetting(new NumberSetting<Integer>("Base CPS", "Base click per seconds.", 1, 1, 20, 1));
		this.registerSetting(new NumberSetting<Integer>("Min CPS", "Minimum click per seconds randomization.", 1, 1, 20, 1));
		this.registerSetting(new NumberSetting<Integer>("Max CPS", "Maximum click per seconds randomization.", 1, 1, 20, 1));
		this.registerSetting(new BooleanSetting("AutoBlock", "Automatically blocks for you.", false));
		this.registerSetting(new BooleanSetting("Hover Check", "Blocks only if you are hovering the target.", false));
		this.registerSetting(new NumberSetting<Integer>("Auto Block Ticks", "Autoblock frecuency.", 1, 1, 5, 1));
		this.registerSetting(new BooleanSetting("1.9+ Cooldown", "Use attack cooldown (1.9+).", false));
	}
}
