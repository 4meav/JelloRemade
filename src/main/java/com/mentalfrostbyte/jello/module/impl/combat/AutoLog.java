package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.AutoLog.
 */
@InDevelopment
public class AutoLog extends Module {
	public AutoLog() {
		super(ModuleCategory.COMBAT, "AutoLog", "Automatically logs out");
		this.registerSetting(new NumberSetting<>("Min Health", "Minimum health before it logs you out", 2.5F, 0.0F, 10.0F, 0.01F));
		this.registerSetting(new BooleanSetting("No Totems", "Logs out when you have no totems in inventory", false));
		this.registerSetting(new BooleanSetting("One Time Use", "Disables the mod every time it saves you.", true));
		this.registerSetting(new BooleanSetting("Smart Enable", "Re enables the mod when you get enough health.", false));
	}
}
