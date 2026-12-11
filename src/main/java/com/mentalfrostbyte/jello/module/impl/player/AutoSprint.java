package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.player.AutoSprint.
 */
@InDevelopment
public class AutoSprint extends Module {
	public AutoSprint() {
		super(ModuleCategory.PLAYER, "AutoSprint", "Sprints for you");
		this.registerSetting(new BooleanSetting("NoJumpDelay", "Removes delay onJump.", false));
	}
}
