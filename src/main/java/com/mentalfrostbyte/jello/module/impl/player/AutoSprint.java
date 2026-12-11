package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.player.AutoSprint.
 * <p>Renamed from "AutoSprint" (research 07 §B); the legacy name keeps old configs and keybinds loading.
 */
@InDevelopment
public class AutoSprint extends Module {
	public AutoSprint() {
		super(ModuleCategory.PLAYER, "Sprint", "Sprints for you");
		this.addLegacyName("AutoSprint");
		this.registerSetting(new BooleanSetting("NoJumpDelay", "Removes delay onJump.", false));
	}
}
